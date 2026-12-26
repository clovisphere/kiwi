(ns kiwi.pdf.view
  "Turns an invoice into the strings printed on the page."
  (:require [clojure.string :as str]
            [kiwi.lib.currency :as currency]
            [kiwi.lib.lang :as lang])
  (:import (java.time LocalDate)
           (java.util Locale)))

(defn- money [amount decimals]
  (String/format Locale/US (str "%,." decimals "f") (to-array [(bigdec amount)])))

(defn- plain [number]
  (.toPlainString (.stripTrailingZeros (bigdec number))))

(defn- lines [text]
  (if (str/blank? text) [] (str/split-lines (str/trim text))))

(defn- payment-row [line]
  (let [[label value] (str/split line #":(\s+|$)" 2)]
    (if value
      {:label label :value value}
      {:label nil :value line})))

(defn- payment-block
  "One method of payment: a first line without a colon is its title, \"Label: value\" lines are aligned."
  [text]
  (let [[head & more :as all] (lines text)
        title? (and (seq more) (nil? (:label (payment-row head))))]
    {:title (when title? head)
     :rows (map payment-row (if title? more all))}))

(defn- payment-blocks
  "Blank lines separate one method of payment from the next."
  [text]
  (if (str/blank? text)
    []
    (map payment-block (str/split (str/trim text) #"\n\s*\n"))))

(defn- party [tax-label {:keys [name address email tax-id]}]
  {:name name
   :email (or email "")
   :lines (cond-> (lines address)
            (not (str/blank? email)) (conj email)
            (not (str/blank? tax-id)) (conj (str tax-label tax-id)))})

(defn view
  "The invoice as the strings printed on the page, in its language. Zero discount and tax are left out."
  [{:keys [currency items subtotal discount discount-rate tax tax-rate total] :as invoice}]
  (let [code (:lang invoice "en")
        labels (lang/labels code)
        decimals (:decimals (currency/lookup currency) 2)
        amount #(lang/number code (money % decimals))
        date #(lang/date code (LocalDate/parse %))
        rated (fn [label rate] (str label " (" (lang/percent code (lang/number code (plain rate))) ")"))]
    {:labels labels
     :number (if (:no-number invoice) "" (:number invoice))
     :date (date (:date invoice))
     :due-date (date (:due-date invoice))
     :po (:po invoice)
     :void (boolean (:void invoice))
     :sender (party (:tax-id labels) (:sender invoice))
     :client (party (:tax-id labels) (:client invoice))
     :items (for [{:keys [description qty unit price] line :total} items]
              {:description description
               :qty (str (lang/number code (plain qty)) (when unit (str " " unit)))
               :price (let [places (max decimals (.scale (.stripTrailingZeros (bigdec price))))]
                        (lang/number code (money price places)))
               :amount (amount line)})
     :currency currency
     :subtotal (amount subtotal)
     :discount (when (pos? discount-rate)
                 {:label (rated (:discount labels) discount-rate) :amount (str "-" (amount discount))})
     :tax (when (pos? tax-rate)
            {:label (rated (:tax labels) tax-rate) :amount (amount tax)})
     :total (lang/total code currency (amount total))
     :payment (payment-blocks (:payment invoice))
     :note (lines (:note invoice))}))
