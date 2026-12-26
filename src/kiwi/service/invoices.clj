(ns kiwi.service.invoices
  "The rules for making, voiding and correcting invoices. The command and the web page call
  these functions and add no rules of their own."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [kiwi.lib.currency :as currency]
            [kiwi.lib.errors :refer [fail]]
            [kiwi.lib.money :as money]
            [kiwi.pdf.typst :as typst]
            [kiwi.service.checks :as checks]
            [kiwi.service.clients :as clients]
            [kiwi.service.settings :as settings]
            [kiwi.store.invoices :as store])
  (:import (java.time LocalDate)
           (java.time.temporal ChronoUnit)))

(def all
  "Every issued invoice, oldest number first."
  store/all)

(def pdf-path
  "The invoice's PDF, or nil when the number is not an issued invoice."
  store/pdf-path)

(defn- invoice! [home number]
  (or (store/find-one home number)
      (fail "No invoice " number ". See: kiwi list")))

(defn recent
  "What this client's last 2 invoices used, or nil. Voided invoices don't count."
  [home client-id]
  (let [invoices (->> (all home)
                      (filter #(and (= client-id (get-in % [:client :id])) (not (:void %))))
                      reverse
                      (take 2))]
    (when-let [latest (first invoices)]
      {:currency (:currency latest)
       :discount-rate (:discount-rate latest)
       :tax-rate (:tax-rate latest)
       :items (->> invoices
                   (mapcat (fn [{:keys [currency items]}]
                             (map #(assoc (select-keys % [:description :unit :price]) :currency currency) items)))
                   (reduce (fn [found item]
                             (if (some #(= ((juxt :description :unit) %) ((juxt :description :unit) item)) found)
                               found
                               (conj found item)))
                           []))})))

(defn- checked-item [{:keys [description qty unit price]}]
  (when (str/blank? description)
    (fail "Every item needs a description."))
  (let [qty (money/parse-number qty)]
    (when-not (pos? qty)
      (fail "Quantity must be more than zero for: " description))
    (when (str/starts-with? (str/trim (str price)) "-")
      (fail "Price cannot be negative for: " description))
    {:description (str/trim description) :qty qty :unit unit :price (money/parse-number price)}))

(defn- rate [value label]
  (if (str/blank? (str value))
    0M
    (let [text (str/trim (str value))]
      (when-not (and (re-matches #"\d{1,3}(\.\d{1,4})?" text) (<= (bigdec text) 100M))
        (fail label " is a percentage from 0 to 100, got: " value))
      (bigdec text))))

(defn- invoice-date [value today]
  (if (str/blank? value)
    today
    (try
      (LocalDate/parse (str/trim value))
      (catch java.time.format.DateTimeParseException _
        (fail "Date must look like 2026-12-26, got: " value)))))

(defn build
  "A checked invoice with its totals but no number yet. Saves nothing."
  [home {:keys [client-id items currency discount tax due po date note style payment number no-number]
         :as request} today]
  (let [config (settings/config! home)
        client (clients/find! home client-id)
        currency (checks/known-currency! (or (not-empty currency)
                                             (:currency (recent home client-id))
                                             (:currency client)
                                             (:currency config)))
        items (if (seq items)
                (mapv checked-item items)
                (fail "An invoice needs at least one item."))
        discount-rate (rate discount "Discount")
        tax-rate (rate tax "Tax")
        issued (invoice-date date today)
        days (checks/whole! (if (str/blank? (str due)) (:due config) due) "Due days" 0 3650)
        sums (money/totals items discount-rate tax-rate (:decimals (currency/lookup currency)))]
    (merge
     sums
     (when-let [own (checks/own-number! number)]
       {:number own})
     {:no-number (boolean no-number)
      :date (str issued)
      :due-date (str (.plusDays issued days))
      :currency currency
      :po (str/trim (str po))
      :void false
      :style (settings/known-style! (or (not-empty style) (:style config)))
      :lang (checks/known-lang! (or (not-empty (:lang request)) (:lang client) (:lang config)))
      :sender (select-keys config [:name :address :email :tax-id])
      :client (select-keys client [:id :name :address :email :tax-id])
      :discount-rate discount-rate
      :tax-rate tax-rate
      :payment (or payment (:payment config))
      :note (or note (:note config))
      :logo (:logo config)})))

(defn render!
  "Write an invoice's PDF to `out`. The logo is stored relative to kiwi's folder."
  [home invoice out]
  (typst/render! (update invoice :logo #(some->> % (fs/path home) str)) out))

(defn issue!
  "Make the invoice: take a number, write the PDF and save. A failure leaves nothing behind."
  [home request today]
  (let [invoice (build home request today)
        own (:number invoice)
        number (if own
                 (store/claim-own-number! home own)
                 (store/claim-number! home (:client-id request) (:date invoice)
                                      (:next-number (settings/config! home))))
        invoice (assoc invoice :number number)]
    (try
      (render! home invoice (store/file home number "pdf"))
      (store/save! home invoice)
      (when-not own
        (settings/number-used! home))
      invoice
      (catch Exception e
        (store/discard! home number)
        (throw e)))))

(defn void!
  "Keep the number, stamp the PDF VOID."
  [home number]
  (let [invoice (invoice! home number)]
    (when (:void invoice)
      (fail number " is already void."))
    (let [voided (assoc invoice :void true)]
      (render! home voided (store/file home number "pdf"))
      (store/save! home voided)
      voided)))

(defn edit-request
  "Everything needed to make this invoice again, as it was."
  [home number]
  (let [{:keys [client items currency discount-rate tax-rate date due-date po note style payment lang
                no-number]}
        (invoice! home number)]
    {:client-id (:id client)
     :items (mapv #(select-keys % [:description :qty :unit :price]) items)
     :currency currency
     :discount discount-rate
     :tax tax-rate
     :due (.between ChronoUnit/DAYS (LocalDate/parse date) (LocalDate/parse due-date))
     :po po
     :no-number (boolean no-number)
     :date date
     :note note
     :style style
     :lang (or lang "en")
     :payment payment}))

(defn copy-request
  "The same invoice again, to be dated today: no date, PO number or one-off payment text."
  [home number]
  (dissoc (edit-request home number) :date :po :due :payment))

(defn replace!
  "Issue a corrected invoice, then void the one it replaces."
  [home number request today]
  (when (:void (invoice! home number))
    (fail number " is void and cannot be edited. Copy it instead."))
  (let [replacement (issue! home request today)]
    (try
      (void! home number)
      (catch Exception e
        (throw (ex-info (str (:number replacement) " was created, but " number " could not be voided: " (ex-message e))
                        {:created (:number replacement)}))))
    replacement))
