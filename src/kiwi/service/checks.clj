(ns kiwi.service.checks
  "Checks shared by the services. Each returns the good value or stops with what to fix."
  (:require [clojure.string :as str]
            [kiwi.lib.currency :as currency]
            [kiwi.lib.errors :refer [fail]]
            [kiwi.lib.lang :as lang]))

(defn required!
  "A party on an invoice needs a name and an address."
  [party who]
  (doseq [field [:name :address]]
    (when (str/blank? (field party))
      (fail who " needs a " (name field) "."))))

(defn known-currency!
  "A currency code kiwi knows."
  [code]
  (when-not (currency/lookup code)
    (fail "Unknown currency: " code ". Use a code such as KES or USD."))
  code)

(defn known-lang!
  "A language invoices can be printed in."
  [code]
  (when-not (some #(= code (first %)) lang/languages)
    (fail "Unknown language: " code ". Choose en or fr."))
  code)

(defn whole!
  "A whole number within bounds, from a number or text."
  [value label minimum maximum]
  (let [number (if (string? value) (parse-long (str/trim value)) value)]
    (when-not (and (int? number) (<= minimum number maximum))
      (fail label " must be a whole number from " minimum " to " maximum ", got: " value))
    number))

(defn own-number!
  "A number you typed yourself, or nil. It names the files too, so it is kept plain."
  [value]
  (when-let [number (not-empty (str/trim (str value)))]
    (when-not (re-matches #"[A-Za-z0-9][A-Za-z0-9._-]{0,39}" number)
      (fail "An invoice number is up to 40 letters, digits, dots, dashes or underscores, got: " number))
    number))
