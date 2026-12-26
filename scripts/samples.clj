(ns samples
  "Renders sample invoices with made-up data into out/, to judge the styles by eye."
  (:require [babashka.fs :as fs]
            [kiwi.pdf.typst :as typst]))

(defn- priced [items]
  (for [{:keys [qty price] :as item} items]
    (assoc item :total (* qty price))))

(def ^:private typical
  (let [items (priced [{:description "Payment integration consulting" :qty 12M :unit "h" :price 8000M}
                       {:description "API design review" :qty 4M :unit "h" :price 8000M}
                       {:description "Hosting and monitoring, December" :qty 1M :unit nil :price 4500M}])]
    {:number "INV-2026-12-001" :date "2026-12-26" :due-date "2027-01-09" :currency "KES"
     :po "" :void false :logo nil
     :sender {:name "Jane Example" :address "14 Sample Road, Kilimani\nNairobi, Kenya"
              :email "jane@example.com" :tax-id "P000000000X"}
     :client {:name "Acme Logistics Ltd" :address "2 Demo Street, Industrial Area\nNairobi, Kenya"
              :email "accounts@example.org" :tax-id ""}
     :items items :subtotal 132500M :discount-rate 0M :discount 0M :tax-rate 0M :tax 0M :total 132500M
     :payment (str "M-PESA\nPaybill: 000000\nAccount: INV-2026-12-001\n\n"
                   "Bank transfer\nBank: Example Bank\nAccount name: Jane Example\nAccount no.: 0000000000")
     :note "Thank you! Covers work done in December."}))

(def ^:private long-one
  (let [items (priced (for [n (range 1 41)]
                        {:description (str "Line " n (when (zero? (mod n 7))
                                                       " - a much longer description that has to wrap onto a second line without pushing the figures out of place"))
                         :qty 2M :unit "h" :price 1000M}))]
    (assoc typical
           :po "PO-7781" :items items :subtotal 80000M :discount-rate 10M :discount 8000M
           :tax-rate 16M :tax 11520M :total 83520M)))

(defn- custom-logo []
  (let [file (str (fs/path "out" "custom-logo.svg"))]
    (spit file (str "<svg xmlns='http://www.w3.org/2000/svg' width='320' height='90'>"
                    "<rect width='320' height='90' rx='14' fill='#1d4ed8'/>"
                    "<path d='M30 66 55 24l25 42z' fill='#fff'/>"
                    "<rect x='100' y='30' width='190' height='12' rx='6' fill='#fff'/>"
                    "<rect x='100' y='52' width='130' height='12' rx='6' fill='#93c5fd'/></svg>"))
    file))

(defn -main [& _]
  (fs/create-dirs "out")
  (let [logo (custom-logo)]
    (doseq [style ["classic" "fresh" "bold"]
            [label invoice] [["sample" typical] ["long" (assoc long-one :logo logo)]]]
      (let [invoice (assoc invoice :style style)]
        (typst/render! invoice (str "out/" label "-" style ".pdf"))
        (typst/compile! invoice (str "out/" label "-" style "-{p}.png")))))
  (println "✅ Samples are in out/"))
