(ns kiwi.service.invoices-test
  (:require [babashka.fs :as fs]
            [kiwi.service.clients :as clients]
            [kiwi.service.invoices :as invoices]
            [kiwi.service.settings :as settings]
            [kiwi.pdf.typst :as typst]
            [clojure.test :refer [deftest is use-fixtures]])
  (:import (java.time LocalDate)))

(def ^:dynamic *home* nil)

(def config {:name "Jane Example" :address "1 Sample Road\nNairobi" :email "" :tax-id ""
             :currency "KES" :due 14 :payment "M-PESA\nPaybill: 000000" :note "Thanks" :style "fresh"})

(def request {:client-id "acme" :items [{:description "Consulting" :qty 12M :unit "h" :price 80M}]})

(def today (LocalDate/of 2026 12 26))

(use-fixtures :each
  (fn [test]
    (fs/with-temp-dir [dir {:prefix "kiwi-test-"}]
      (binding [*home* (str dir)]
        (settings/save-config! *home* config)
        (clients/add! *home* {:id "acme" :name "Acme" :address "2 Demo Street"})
        (test)))))

(defn- issue!
  ([] (issue! request today))
  ([request] (issue! request today))
  ([request date] (invoices/issue! *home* request date)))

(defn- refused? [pattern f]
  (try (f) false
       (catch clojure.lang.ExceptionInfo e (boolean (re-find pattern (ex-message e))))))

(deftest numbers-name-the-client-and-date-and-count-per-client-each-month
  (clients/add! *home* {:id "bolt-co" :name "Bolt" :address "x"})
  (is (= "ACME-261226-001" (:number (issue!))))
  (is (= "ACME-261227-002" (:number (issue! request (LocalDate/of 2026 12 27)))))
  (is (= "BOLT-CO-261226-001" (:number (issue! (assoc request :client-id "bolt-co")))))
  (is (= "ACME-270102-001" (:number (issue! request (LocalDate/of 2027 1 2)))))
  ;; an invoice dated back to November takes November's number
  (is (= "ACME-261120-001" (:number (issue! (assoc request :date "2026-11-20")))))
  (is (= ["ACME-261120-001" "ACME-261226-001" "BOLT-CO-261226-001" "ACME-261227-002"
          "ACME-270102-001"]
         (map :number (invoices/all *home*)))))

(deftest invoices-numbered-the-old-way-are-kept-but-start-no-count
  (doseq [number ["INV-2026-12-001" "ACME-2612-26-002"]]
    (let [old (assoc (invoices/build *home* request today) :number number)]
      (fs/create-dirs (fs/path *home* "invoices"))
      (spit (str *home* "/invoices/" number ".edn") (pr-str old))
      (is (:void (invoices/void! *home* number)))))
  (is (= "ACME-261226-001" (:number (issue!))))
  (is (= #{"INV-2026-12-001" "ACME-2612-26-002" "ACME-261226-001"}
         (set (map :number (invoices/all *home*))))))

(deftest starting-number-carries-on-from-the-old-generator
  (settings/save-config! *home* (assoc config :next-number 14))
  (is (= "ACME-261226-014" (:number (issue!))))
  (is (= "ACME-261226-015" (:number (issue!))))
  (is (= "ACME-270102-001" (:number (issue! request (LocalDate/of 2027 1 2))))))

(deftest concurrent-issues-get-distinct-numbers
  (let [running (doall (repeatedly 4 #(future (:number (issue!)))))]
    (is (= 4 (count (set (map deref running)))))
    (is (= 4 (count (invoices/all *home*))))))

(deftest failed-render-uses-no-number
  (with-redefs [typst/render! (fn [& _] (throw (ex-info "boom" {})))]
    (is (refused? #"boom" #(issue!))))
  (is (empty? (invoices/all *home*)))
  (is (= "ACME-261226-001" (:number (issue!)))))

(deftest an-existing-pdf-is-never-overwritten
  (fs/create-dirs (fs/path *home* "invoices"))
  (spit (str *home* "/invoices/ACME-261226-001.pdf") "sent to a client")
  (is (= "ACME-261226-002" (:number (issue!))))
  (is (= "sent to a client" (slurp (str *home* "/invoices/ACME-261226-001.pdf")))))

(deftest amounts-survive-saving-exactly
  (issue! (assoc request :tax 16M))
  (let [saved (first (invoices/all *home*))]
    (is (= [960.00M 153.60M 1113.60M] ((juxt :subtotal :tax :total) saved)))
    (is (every? decimal? ((juxt :subtotal :tax :total) saved)))))

(deftest due-date-follows-the-invoice-date
  (is (= "2027-01-09" (:due-date (issue!))))
  (let [backdated (issue! (assoc request :date "2025-12-20" :due 30))]
    (is (= ["ACME-251220-001" "2025-12-20" "2026-01-19"] ((juxt :number :date :due-date) backdated)))))

(deftest broken-edn-names-the-file-and-is-kept
  (spit (str *home* "/clients.edn") "[{")
  (is (refused? #"clients\.edn" #(clients/all *home*)))
  (is (refused? #"clients\.edn" #(clients/add! *home* {:id "b" :name "B" :address "x"})))
  (is (= "[{" (slurp (str *home* "/clients.edn")))))

(deftest bad-input-is-refused-and-nothing-is-issued
  (doseq [[change pattern] [[{:client-id "nobody"} #"client"]
                            [{:items []} #"item"]
                            [{:items [{:description " " :qty 1M :price 1M}]} #"description"]
                            [{:items [{:description "x" :qty 0M :price 1M}]} #"Quantity"]
                            [{:items [{:description "x" :qty 1M :price -1M}]} #"Price"]
                            [{:tax -1M} #"Tax"]
                            [{:discount 101M} #"Discount"]
                            [{:due -1} #"Due"]
                            [{:due "soon"} #"Due"]
                            [{:date "26/12/2026"} #"Date"]
                            [{:currency "ZZZ"} #"currency"]
                            [{:style "neon"} #"style"]]]
    (is (refused? pattern #(issue! (merge request change))) (pr-str change)))
  (is (empty? (invoices/all *home*))))

(deftest name-and-address-are-required
  (is (refused? #"address" #(settings/save-config! *home* (assoc config :address " "))))
  (is (refused? #"name" #(clients/add! *home* {:id "b" :name "" :address "x"}))))

(deftest client-ids-are-safe-and-unique
  (is (refused? #"already" #(clients/add! *home* {:id "acme" :name "A" :address "x"})))
  (is (refused? #"id" #(clients/add! *home* {:id "Acme Ltd" :name "A" :address "x"}))))

(deftest editing-a-client-leaves-old-invoices-alone
  (issue!)
  (spit (str *home* "/clients.edn") (pr-str [{:id "acme" :name "Renamed" :address "x"}]))
  (is (= "Acme" (get-in (first (invoices/all *home*)) [:client :name]))))

(deftest a-logo-is-copied-and-each-invoice-keeps-its-own
  (let [original (str (fs/path *home* "mine.svg"))
        svg "<svg xmlns='http://www.w3.org/2000/svg' width='9' height='9'/>"]
    (spit original svg)
    (settings/set-logo! *home* "mine.svg" (fs/read-all-bytes original))
    (fs/delete original)
    (let [first-invoice (issue!)]
      (settings/set-logo! *home* "new.svg" (.getBytes (str svg " ")))
      (is (not= (:logo first-invoice) (:logo (issue!))))
      (is (fs/exists? (fs/path *home* (:logo first-invoice))))
      (is (nil? (:logo (settings/remove-logo! *home*)))))))

(deftest a-wrong-or-huge-logo-is-refused
  (let [before (settings/load-config *home*)]
    (is (refused? #"PNG" #(settings/set-logo! *home* "logo.txt" (.getBytes "x"))))
    (is (refused? #"2 MB" #(settings/set-logo! *home* "logo.png" (byte-array (inc (* 2 1024 1024))))))
    (is (= before (settings/load-config *home*)))))

(deftest recent-uses-only-that-clients-last-two-non-void
  (clients/add! *home* {:id "other" :name "Other" :address "x"})
  (let [item (fn [name price] {:description name :qty 1M :price price})]
    (issue! (assoc request :items [(item "Too old" 1M)]))
    (issue! (assoc request :items [(item "Hosting" 5M) (item "Consulting" 70M)]))
    (issue! (assoc request :items [(item "Consulting" 80M)] :currency "USD" :tax 16M))
    (issue! (assoc request :client-id "other" :items [(item "Secret" 9M)]))
    (invoices/void! *home* (:number (issue! (assoc request :items [(item "Mistake" 2M)]))))
    (let [recent (invoices/recent *home* "acme")]
      (is (= [["Consulting" 80M "USD"] ["Hosting" 5M "KES"]]
             (map (juxt :description :price :currency) (:items recent))))
      (is (= ["USD" 16M] ((juxt :currency :tax-rate) recent))))
    (is (nil? (invoices/recent *home* "nobody")))))

(deftest currency-comes-from-the-last-invoice-then-the-client-then-you
  (is (= "KES" (:currency (invoices/build *home* request today))))
  (clients/add! *home* {:id "us" :name "US" :address "x" :currency "USD"})
  (is (= "USD" (:currency (invoices/build *home* (assoc request :client-id "us") today))))
  (issue! (assoc request :client-id "us" :currency "EUR"))
  (is (= "EUR" (:currency (invoices/build *home* (assoc request :client-id "us") today)))))

(deftest copy-gets-a-new-number-and-date-but-keeps-the-rest
  (let [original (issue! (assoc request :style "bold" :po "PO-1" :tax 16M :date "2026-11-01"))
        copy (issue! (invoices/copy-request *home* (:number original)))]
    (is (= ["ACME-261226-001" "2026-12-26" "" "bold" (:total original)]
           ((juxt :number :date :po :style :total) copy)))))

(deftest void-keeps-the-number-and-the-next-issue-skips-it
  (let [number (:number (issue!))
        before (vec (fs/read-all-bytes (invoices/pdf-path *home* number)))]
    (is (:void (invoices/void! *home* number)))
    (is (not= before (vec (fs/read-all-bytes (invoices/pdf-path *home* number)))))
    (is (refused? #"already" #(invoices/void! *home* number)))
    (is (= "ACME-261226-002" (:number (issue!))))))

(deftest a-failed-void-changes-nothing
  (let [number (:number (issue!))]
    (with-redefs [typst/render! (fn [& _] (throw (ex-info "boom" {})))]
      (is (refused? #"boom" #(invoices/void! *home* number))))
    (is (false? (:void (first (invoices/all *home*)))))))

(deftest replace-voids-the-old-and-issues-the-next
  (let [old (:number (issue!))
        new-one (invoices/replace! *home* old (assoc (invoices/edit-request *home* old) :note "Fixed") today)]
    (is (= "ACME-261226-002" (:number new-one)))
    (is (= [true false] (map :void (invoices/all *home*))))))

(deftest a-failed-or-impossible-replace-changes-nothing
  (let [old (:number (issue!))]
    (is (refused? #"Tax" #(invoices/replace! *home* old (assoc request :tax 500M) today)))
    (is (= [false] (map :void (invoices/all *home*))))
    (invoices/void! *home* old)
    (is (refused? #"void" #(invoices/replace! *home* old request today)))
    (is (= 1 (count (invoices/all *home*))))))

(deftest only-real-invoice-numbers-reach-a-file
  (issue!)
  (is (invoices/pdf-path *home* "ACME-261226-001"))
  (is (nil? (invoices/pdf-path *home* "../config")))
  (is (nil? (invoices/pdf-path *home* "ACME-261226-999"))))

(deftest the-language-follows-the-request-then-the-client-then-you
  (is (= "en" (:lang (invoices/build *home* request today))))
  (clients/add! *home* {:id "fr" :name "Société" :address "Lubumbashi" :lang "fr"})
  (is (= "fr" (:lang (invoices/build *home* (assoc request :client-id "fr") today))))
  (is (= "en" (:lang (invoices/build *home* (assoc request :client-id "fr" :lang "en") today))))
  (settings/save-config! *home* (assoc config :lang "fr"))
  (is (= "fr" (:lang (invoices/build *home* request today))))
  (is (refused? #"language" #(invoices/build *home* (assoc request :lang "xx") today)))
  (let [original (issue! (assoc request :lang "en"))]
    (is (= "en" (:lang (issue! (invoices/copy-request *home* (:number original))))))))

(deftest a-broken-hand-edit-is-reported-and-nothing-is-overwritten
  (let [file (str (fs/path *home* "clients.edn"))
        ;; the first list closes too early, so a second client trails behind it
        broken "[{:id \"acme\" :name \"Acme\" :address \"x\"}]\n {:id \"beta\"}]"]
    (spit file broken)
    (is (refused? #"clients\.edn" #(clients/all *home*)))
    (is (refused? #"clients\.edn" #(clients/add! *home* {:id "c" :name "C" :address "y"})))
    (is (= broken (slurp file))))
  (spit (str (fs/path *home* "config.edn")) "{:name \"Jane\"} :payment \"M-PESA\"}")
  (is (refused? #"config\.edn" #(settings/load-config *home*))))

(deftest a-new-next-number-applies-even-after-invoices-exist
  (is (= "ACME-261226-001" (:number (issue!))))
  (settings/save-config! *home* (assoc config :next-number 57))
  (is (= "ACME-261226-057" (:number (issue!))))
  (is (= "ACME-261226-058" (:number (issue!))))
  (is (= "ACME-270102-001" (:number (issue! request (LocalDate/of 2027 1 2))))))

(deftest a-next-number-already-passed-never-reuses-one
  (settings/save-config! *home* (assoc config :next-number 14))
  (issue!)
  (settings/save-config! *home* (assoc config :next-number 3))
  (is (= "ACME-261226-015" (:number (issue!)))))

(deftest a-logo-that-is-not-a-picture-is-refused-before-it-breaks-invoices
  (is (refused? #"picture" #(settings/set-logo! *home* "logo.png" (.getBytes "not a picture"))))
  (is (nil? (:logo (settings/load-config *home*))))
  (is (:number (issue!))))

(deftest your-own-number-names-the-invoice
  (let [invoice (issue! (assoc request :number "PO.2026_7"))]
    (is (= "PO.2026_7" (:number invoice)))
    (is (invoices/pdf-path *home* "PO.2026_7"))
    (is (= ["PO.2026_7"] (map :number (invoices/all *home*))))
    ;; it used none of the usual count
    (is (= "ACME-261226-001" (:number (issue!))))))

(deftest a-number-that-is-taken-or-unsafe-is-refused-and-nothing-changes
  (issue! (assoc request :number "A-1"))
  (let [pdf #(vec (fs/read-all-bytes (invoices/pdf-path *home* "A-1")))
        before (pdf)]
    (is (refused? #"already" #(issue! (assoc request :number "A-1"))))
    (is (= before (pdf))))
  (doseq [number ["2026/004" "../config" "a b"]]
    (is (refused? #"letters, digits" #(issue! (assoc request :number number))) number))
  (is (= 1 (count (invoices/all *home*)))))

(deftest a-hidden-number-is-still-kept-and-stays-hidden-on-copies
  (let [invoice (issue! (assoc request :no-number true))]
    (is (= "ACME-261226-001" (:number invoice)))
    (is (:no-number (issue! (invoices/copy-request *home* (:number invoice)))))))
