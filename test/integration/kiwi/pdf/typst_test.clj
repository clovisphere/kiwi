(ns kiwi.pdf.typst-test
  (:require [babashka.fs :as fs]
            [kiwi.pdf.view :as view]
            [kiwi.pdf.typst :as typst]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]))

(def sample-invoice
  {:number "INV-2026-014" :date "2026-12-26" :due-date "2027-01-09" :currency "KES"
   :po "" :void false :style "fresh"
   :sender {:name "Jane Example" :address "1 Sample Road\nNairobi" :email "jane@example.com" :tax-id ""}
   :client {:name "Acme Ltd" :address "2 Demo Street\nKampala" :email "" :tax-id ""}
   :items [{:description "Consulting" :qty 12M :unit "h" :price 80M :total 960M}]
   :subtotal 960M :discount-rate 0M :discount 0M :tax-rate 0M :tax 0M :total 960M
   :payment "M-PESA\nPaybill: 000000" :note "" :logo nil})

(defn- temp-pdf []
  (str (fs/path (fs/create-temp-dir) "a.pdf")))

(defn- pdf? [path]
  (= "%PDF" (String. (byte-array (take 4 (fs/read-all-bytes path))))))

(deftest view-formats-values
  (let [v (view/view (assoc sample-invoice :total 1234.5M))]
    (is (= "KES 1,234.50" (:total v)))
    (is (= "26 Dec 2026" (:date v)))
    (is (= "12 h" (:qty (first (:items v)))))))

(deftest payment-text-becomes-one-block-per-method
  (let [text "M-PESA\nPaybill: 000000\nAccount: INV-1\n\nBank transfer\nBank: Example Bank"]
    (is (= [{:title "M-PESA" :rows [{:label "Paybill" :value "000000"}
                                    {:label "Account" :value "INV-1"}]}
            {:title "Bank transfer" :rows [{:label "Bank" :value "Example Bank"}]}]
           (:payment (view/view (assoc sample-invoice :payment text)))))))

(deftest free-payment-text-stays-as-written
  (is (= [{:title nil :rows [{:label nil :value "Pay by cheque, see https://example.com/pay"}]}]
         (:payment (view/view (assoc sample-invoice :payment "Pay by cheque, see https://example.com/pay")))))
  (is (= [{:title nil :rows [{:label "Paybill" :value "000000"}]}]
         (:payment (view/view (assoc sample-invoice :payment "Paybill: 000000")))))
  (is (= [] (:payment (view/view (assoc sample-invoice :payment ""))))))

(deftest view-uses-the-currencys-decimals
  (is (= "UGX 1,235" (:total (view/view (assoc sample-invoice :currency "UGX" :total 1234.5M))))))

(deftest view-leaves-zero-lines-out
  (let [v (view/view sample-invoice)]
    (is (nil? (:discount v)))
    (is (nil? (:tax v))))
  (let [v (view/view (assoc sample-invoice :discount-rate 10M :discount 96M :tax-rate 16M :tax 138.24M))]
    (is (= {:label "Discount (10%)" :amount "-96.00"} (:discount v)))
    (is (= {:label "Tax (16%)" :amount "138.24"} (:tax v)))))

;; Typst stops on #panic(), so a template that reads any of these fields as code cannot render.
(deftest typed-text-is-never-run-as-typst-code
  (let [trap "A $* \"Co\" <script> #panic()"
        invoice (-> sample-invoice
                    (assoc :po trap :note trap :payment (str trap "\n" trap ": " trap))
                    (assoc-in [:sender :name] trap)
                    (assoc-in [:sender :address] trap)
                    (assoc-in [:client :name] trap)
                    (assoc-in [:items 0 :description] trap))]
    (doseq [style ["classic" "fresh" "bold"]]
      (let [out (temp-pdf)]
        (typst/render! (assoc invoice :style style :lang "fr") out)
        (is (pdf? out) style)))))

(defn- first-page
  "The pixels of the invoice's first page."
  [invoice]
  (let [dir (fs/create-temp-dir)]
    (typst/compile! invoice (str (fs/path dir "page-{p}.png")))
    (vec (fs/read-all-bytes (fs/path dir "page-1.png")))))

(deftest a-voided-invoice-looks-different-in-every-style
  (doseq [style ["classic" "fresh" "bold"]]
    (let [invoice (assoc sample-invoice :style style)]
      (is (not= (first-page invoice) (first-page (assoc invoice :void true))) style))))

(deftest render-failure-reports-and-leaves-nothing
  (let [out (temp-pdf)]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Logo"
                          (typst/render! (assoc sample-invoice :logo "/no/such.png") out)))
    (is (not (fs/exists? out)))))

(deftest broken-logo-file-reports-typsts-reason
  (let [logo (str (fs/path (fs/create-temp-dir) "logo.png"))
        out (temp-pdf)]
    (spit logo "not a picture")
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"(?i)image"
                          (typst/render! (assoc sample-invoice :logo logo) out)))
    (is (not (fs/exists? out)))))

(deftest missing-typst-says-how-to-install-it
  (with-redefs [typst/typst-bin (constantly "no-such-typst")]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Install"
                          (typst/render! sample-invoice (temp-pdf))))))

(deftest a-french-invoice-reads-as-french
  (let [v (view/view (assoc sample-invoice :lang "fr" :total 1234567.5M :discount-rate 10M :discount 96M
                            :client (assoc (:client sample-invoice) :tax-id "X1")))]
    (is (= "1\u00a0234\u00a0567,50 KES" (:total v)))
    (is (= "26 décembre 2026" (:date v)))
    (is (= ["Facture" "Total à payer"] ((juxt :invoice :total-due) (:labels v))))
    (is (= "Remise (10\u00a0%)" (:label (:discount v))))
    (is (= "N° fiscal : X1" (last (:lines (:client v))))))
  (is (= "Invoice" (:invoice (:labels (view/view sample-invoice))))))

(defn- all-pages [invoice]
  (let [dir (fs/create-temp-dir)]
    (typst/compile! invoice (str (fs/path dir "page-{p}.png")))
    (mapv #(vec (fs/read-all-bytes %)) (sort (map str (fs/list-dir dir "*.png"))))))

(deftest the-last-line-of-long-notes-and-payment-details-is-printed
  (let [numbered (fn [n] (str/join "\n" (map #(str "Line " %) (range n))))
        methods (fn [n] (str/join "\n\n" (map #(str "Bank " % "\nAccount: 1") (range n))))]
    (doseq [[field text] [[:note (numbered 90)] [:payment (methods 30)] [:payment (numbered 90)]]]
      (is (not= (all-pages (assoc sample-invoice field (str text "\nLast AAAA")))
                (all-pages (assoc sample-invoice field (str text "\nLast BBBB"))))
          (str field)))))

(deftest a-price-finer-than-the-currency-is-shown-in-full
  (let [v (view/view (assoc sample-invoice :currency "UGX"
                            :items [{:description "Bolts" :qty 10M :price 10.5M :total 105M}]))]
    (is (= ["10.5" "105"] ((juxt :price :amount) (first (:items v)))))))

(deftest french-says-premier
  (let [date #(:date (view/view (assoc sample-invoice :lang "fr" :date %)))]
    (is (= ["1er janvier 2027" "2 janvier 2027"] (map date ["2027-01-01" "2027-01-02"])))))

(deftest a-hidden-number-is-not-printed
  (is (= "" (:number (view/view (assoc sample-invoice :no-number true)))))
  (doseq [style ["classic" "fresh" "bold"]]
    (let [invoice (assoc sample-invoice :style style :no-number true)]
      ;; two invoices that differ only in the hidden number look the same
      (is (= (first-page invoice) (first-page (assoc invoice :number "OTHER-9"))) style))))
