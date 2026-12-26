(ns kiwi.lib.lang
  "The words printed on an invoice, in each language kiwi supports."
  (:require [clojure.string :as str]))

(def languages
  "Code and name of each invoice language; the first is the default."
  [["en" "English"] ["fr" "Français"]])

(def ^:private months
  {"en" ["Jan" "Feb" "Mar" "Apr" "May" "Jun" "Jul" "Aug" "Sep" "Oct" "Nov" "Dec"]
   "fr" ["janvier" "février" "mars" "avril" "mai" "juin" "juillet" "août" "septembre" "octobre" "novembre" "décembre"]})

(def labels
  "The fixed words on the page."
  {"en" {:invoice "Invoice" :issued "Issued" :po "PO: " :total-due "Total due" :due "Due"
         :from "From" :to "To" :description "Description" :qty "Qty" :price "Price" :amount "Amount"
         :subtotal "Subtotal" :discount "Discount" :tax "Tax" :tax-id "Tax ID: "
         :payment "Payment" :notes "Notes" :page "Page" :of "of" :void "VOID"}
   "fr" {:invoice "Facture" :issued "Émise le" :po "Réf. commande : " :total-due "Total à payer" :due "Échéance :"
         :from "De" :to "À" :description "Désignation" :qty "Qté" :price "Prix unitaire" :amount "Montant"
         :subtotal "Sous-total" :discount "Remise" :tax "TVA" :tax-id "N° fiscal : "
         :payment "Paiement" :notes "Notes" :page "Page" :of "sur" :void "ANNULÉE"}})

(defn date
  "26 Dec 2026, or 26 décembre 2026."
  [lang ^java.time.LocalDate day]
  (str (.getDayOfMonth day) (when (and (= "fr" lang) (= 1 (.getDayOfMonth day))) "er") " " (nth (months lang) (dec (.getMonthValue day))) " " (.getYear day)))

(defn number
  "Turn an English-formatted number into the language's habit: 1,234.50 or 1 234,50."
  [lang text]
  (if (= "fr" lang)
    ;; no-break spaces keep a figure on one line
    (str/escape text {\, "\u00a0" \. ","})
    text))

(defn total
  "An amount with its currency, where the language puts it."
  [lang currency amount]
  (if (= "fr" lang)
    (str amount " " currency)
    (str currency " " amount)))

(defn percent
  "\"16%\", or \"16 %\" in French."
  [lang rate]
  (if (= "fr" lang) (str rate "\u00a0%") (str rate "%")))
