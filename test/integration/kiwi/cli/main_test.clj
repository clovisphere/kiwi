(ns kiwi.cli.main-test
  (:require [babashka.fs :as fs]
            [kiwi.service.invoices :as invoices]
            [kiwi.service.settings :as settings]
            [kiwi.cli.main :as main]
            [kiwi.lib.currency :as currency]
            [clojure.string :as str]
            [clojure.test :refer [deftest is use-fixtures]]))

(def ^:dynamic *home* nil)

(use-fixtures :each
  (fn [test]
    (fs/with-temp-dir [dir {:prefix "kiwi-test-"}]
      (binding [*home* (str dir)]
        (with-redefs [currency/system-country (constantly "KE")]
          (test))))))

(defn- run
  "Run a command with typed answers, returning [exit-code everything-printed]."
  [answers & args]
  (let [code (atom nil)
        out (with-out-str
              (binding [*err* *out*]
                (with-in-str (str (str/join "\n" answers) "\n")
                  (reset! code (main/run args *home*)))))]
    [@code out]))

(def init-answers
  ["Jane Example"
   "1 Sample Road" "Nairobi" ""          ; address
   "" ""                                 ; email, tax ID
   ""                                    ; currency: keep the suggestion
   ""                                    ; invoice language
   "1,4" "123456" "INV" "Example Bank" "Jane Example" "0100" ; paybill and bank
   "" "" "" ""])                         ; note, due days, style, next number

(def client-answers ["Acme Ltd" "2 Demo Street" "" "" "" "" ""])

(defn- set-up! []
  (assert (zero? (first (apply run init-answers ["init"]))))
  (assert (zero? (first (apply run client-answers ["client" "add" "acme"])))))

(defn- invoices []
  (invoices/all *home*))

(deftest init-suggests-the-currency-and-builds-mpesa-blocks
  (set-up!)
  (let [config (settings/load-config *home*)]
    (is (= "KES" (:currency config)))
    (is (= "1 Sample Road\nNairobi" (:address config)))
    (is (= (str "M-PESA\nPaybill: 123456\nAccount: INV\n\n"
                "Bank transfer\nBank: Example Bank\nAccount name: Jane Example\nAccount no.: 0100")
           (:payment config)))))

(deftest running-init-again-keeps-everything-on-enter
  (set-up!)
  (let [before (settings/load-config *home*)]
    (is (zero? (first (apply run (repeat 13 "") ["init"]))))
    (is (= before (settings/load-config *home*)))))

(deftest one-line-invoice
  (set-up!)
  (let [[code out] (run [] "new" "acme" "--item" "Consulting, 12h @ 80" "--item" "Hosting, 1 @ 40" "--tax" "16")]
    (is (= 0 code))
    (is (str/includes? out "Created ACME-"))
    (is (str/includes? out "KES 1,160.00"))
    (is (= 2 (count (:items (first (invoices))))))))

(deftest a-bad-item-or-a-mistyped-flag-creates-nothing
  (set-up!)
  (doseq [[args message] [[["--item" "nonsense"] "Expected"]
                          [["--item" "x, 1 @ 5" "--taxes" "16"] "taxes"]
                          [["--item" "x, 1 @ 5" "--tax" "900"] "Tax"]]]
    (let [[code out] (apply run [] "new" "acme" args)]
      (is (= 1 code) out)
      (is (str/includes? out message) out)))
  (is (empty? (invoices))))

(deftest guided-invoice-asks-and-enter-skips-the-extras
  (set-up!)
  (let [[code out] (run ["acme" ""                        ; client, currency
                         "Consulting" "12h" "80"          ; a new item
                         ""                               ; no more items
                         "" "" "" "" "" "" "" ""]         ; discount tax due po date number note payment
                        "new")]
    (is (= 0 code) out)
    (is (= [960.00M "KES" 0M 0M ""]
           ((juxt :total :currency :discount-rate :tax-rate :po) (first (invoices)))))))

(deftest guided-invoice-offers-what-was-billed-before
  (set-up!)
  (run [] "new" "acme" "--item" "Consulting, 1h @ 80" "--tax" "16")
  (let [[code out] (run ["" "1" "3" "" "" "" "" "" "" "" "" "" ""] "new" "acme" "--style" "bold")
        invoice (last (invoices))]
    (is (= 0 code) out)
    (is (str/includes? out "1) Consulting"))
    (is (str/includes? out "last time: 16"))
    (is (= [[3M 80M] 0M "bold"]
           [((juxt :qty :price) (first (:items invoice))) (:tax-rate invoice) (:style invoice)]))))

(deftest a-slip-while-typing-asks-again-and-running-out-of-input-stops
  (set-up!)
  (let [[code out] (run ["acme" "" "Consulting" "lots" "2" "5" "" "" "abc" "" "" "" "" "" "" ""] "new")]
    (is (= 0 code) out)
    (is (= 10.00M (:total (first (invoices))))))
  (let [[code out] (run ["acme"] "new")]
    (is (= 1 code) out))
  (is (= 1 (count (invoices)))))

(deftest before-init-it-says-what-to-do
  (let [[code out] (run [] "new" "acme" "--item" "x, 1 @ 5")]
    (is (= 1 code))
    (is (str/includes? out "kiwi init"))))

(deftest list-copy-and-void
  (set-up!)
  (run [] "new" "acme" "--item" "x, 1 @ 5")
  (let [number (:number (first (invoices)))]
    (is (zero? (first (run [] "copy" number))))
    (is (zero? (first (run [] "void" number))))
    (let [[_ out] (run [] "list")
          rows (str/split-lines out)]
      (is (re-find #"VOID" (first (filter #(str/includes? % number) rows))) out)
      (is (= 1 (count (filter #(str/includes? % "VOID") rows))) out)
      (is (str/includes? out "Acme Ltd")))
    (is (= 1 (first (run [] "open" "ACME-990101-001"))))))

(deftest logo-set-and-removed
  (set-up!)
  (let [logo (str (fs/path *home* "me.svg"))]
    (spit logo "<svg xmlns='http://www.w3.org/2000/svg' width='9' height='9'/>")
    (is (zero? (first (run [] "logo" logo))))
    (is (:logo (settings/load-config *home*)))
    (is (zero? (first (run [] "logo" "--remove"))))
    (is (nil? (:logo (settings/load-config *home*)))))
  (let [[code out] (run [] "logo" "/no/such.png")]
    (is (= 1 code))
    (is (str/includes? out "/no/such.png"))))

(deftest quitting-init-halfway-saves-nothing
  ;; answers stop after the style question, before the last one
  (is (= 1 (first (apply run (pop init-answers) ["init"]))))
  (is (nil? (settings/load-config *home*))))

(deftest lang-flag-makes-a-french-invoice
  (set-up!)
  (let [[code out] (run [] "new" "acme" "--item" "Conseil, 1h @ 80" "--lang" "fr")]
    (is (= 0 code) out)
    (is (str/includes? out "80,00 KES"))
    (is (= "fr" (:lang (first (invoices)))))))

(deftest guided-invoice-keeps-the-flags-you-gave
  (set-up!)
  (let [[code out] (run ["" "Consulting" "1" "100" "" "" "" "" "" "" "" "" ""]
                        "new" "acme" "--tax" "16" "--discount" "10" "--due" "45" "--po" "PO-9")
        invoice (first (invoices))]
    (is (= 0 code) out)
    (is (= [16M 10M "PO-9" 104.40M] ((juxt :tax-rate :discount-rate :po :total) invoice)))
    (is (= (str (.plusDays (java.time.LocalDate/parse (:date invoice)) 45)) (:due-date invoice)))))

(deftest the-number-can-be-typed-or-left-off
  (set-up!)
  (is (zero? (first (run [] "new" "acme" "--item" "x, 1 @ 5" "--number" "A-7"))))
  (is (zero? (first (run [] "new" "acme" "--item" "x, 1 @ 5" "--no-number"))))
  (is (= [["A-7" false] [true true]]
         (map (fn [{:keys [number no-number]}]
                [(if no-number (str/starts-with? number "ACME-") number) (boolean no-number)])
              (sort-by :no-number (invoices))))))
