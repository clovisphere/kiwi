(ns kiwi.pdf
  "Turns an invoice into a PDF with Typst."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [cheshire.core :as json]
            [clojure.string :as str]
            [kiwi.currency :as currency]
            [kiwi.lang :as lang])
  (:import (java.time LocalDate)
           (java.util Locale)))

(def ^:private root
  (str (fs/parent (fs/parent (fs/parent (fs/absolutize *file*))))))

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
     :number (:number invoice)
     :date (date (:date invoice))
     :due-date (date (:due-date invoice))
     :po (:po invoice)
     :void (boolean (:void invoice))
     :sender (party (:tax-id labels) (:sender invoice))
     :client (party (:tax-id labels) (:client invoice))
     :items (for [{:keys [description qty unit price] line :total} items]
              {:description description
               :qty (str (lang/number code (plain qty)) (when unit (str " " unit)))
               :price (amount price)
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

(defn typst-bin
  "The Typst program to run."
  []
  (or (System/getenv "KIWI_TYPST") "typst"))

(defn- run-typst! [dir out]
  (let [result (try
                 (process/sh {:out :string :err :string}
                             (typst-bin) "compile"
                             "--root" dir
                             "--font-path" (str (fs/path root "fonts"))
                             "--ignore-system-fonts"
                             "--input" "data=/data.json"
                             (str (fs/path dir "invoice.typ")) out)
                 (catch java.io.IOException e
                   (throw (ex-info "Typst was not found. Install it: brew install typst (https://typst.app)" {} e))))]
    (when-not (zero? (:exit result))
      (throw (ex-info (str "Could not make the PDF:\n" (:err result)) {})))))

(defn compile!
  "Lay the invoice out into `out`, a .pdf path or a .png pattern containing {p}."
  [{:keys [style logo] :as invoice} out]
  (let [logo (or logo (str (fs/path root "assets" "logo.svg")))]
    (when-not (fs/exists? logo)
      (throw (ex-info (str "Logo not found: " logo) {})))
    (fs/with-temp-dir [dir {:prefix "kiwi-"}]
      (let [logo-name (str "logo." (str/lower-case (fs/extension logo)))]
        (fs/copy (fs/path root "templates" "common.typ") (fs/path dir "common.typ"))
        (fs/copy (fs/path root "templates" (str style ".typ")) (fs/path dir "invoice.typ"))
        (fs/copy logo (fs/path dir logo-name))
        (spit (str (fs/path dir "data.json"))
              (json/generate-string (assoc (view invoice) :logo logo-name)))
        (run-typst! (str dir) (str (fs/absolutize out)))))))

(defn render!
  "Write the invoice's PDF to `out-path` and return it. A failure leaves nothing behind."
  [invoice out-path]
  (fs/with-temp-dir [dir {:prefix "kiwi-out-"}]
    (let [draft (str (fs/path dir "invoice.pdf"))]
      (compile! invoice draft)
      (fs/create-dirs (fs/parent (fs/absolutize out-path)))
      (fs/move draft out-path {:replace-existing true})))
  (str out-path))
