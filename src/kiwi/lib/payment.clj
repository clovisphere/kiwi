(ns kiwi.lib.payment
  "Ready-made payment text. It is ordinary text afterwards, free to edit."
  (:require [clojure.string :as str]))

(def kinds
  "The methods kiwi can word for you, in the order they are offered."
  [{:kind :paybill :label "M-Pesa Paybill" :title "M-PESA" :fields ["Paybill" "Account"]}
   {:kind :till :label "M-Pesa Till (Buy Goods)" :title "M-PESA Buy Goods" :fields ["Till"]}
   {:kind :send :label "M-Pesa Send Money" :title "M-PESA Send Money" :fields ["Phone" "Name"]}
   {:kind :bank :label "Bank transfer" :title "Bank transfer" :fields ["Bank" "Account name" "Account no."]}])

(defn block
  "One payment block from the field values, or nil when all are blank."
  [kind values]
  (let [{:keys [title fields]} (first (filter #(= kind (:kind %)) kinds))
        rows (for [[field value] (map vector fields values)
                   :when (not (str/blank? value))]
               (str field ": " (str/trim value)))]
    (when (seq rows)
      (str/join "\n" (cons title rows)))))
