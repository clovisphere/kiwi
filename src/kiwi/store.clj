(ns kiwi.store
  "Everything kiwi keeps, as hand-editable EDN, and the rules for issuing invoices.
  The CLI and web page call these functions and add no rules of their own."
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.pprint :as pprint]
            [clojure.string :as str]
            [kiwi.currency :as currency]
            [kiwi.lang :as lang]
            [kiwi.money :as money]
            [kiwi.pdf :as pdf])
  (:import (java.nio.file FileAlreadyExistsException)
           (java.security MessageDigest)
           (java.time LocalDate)
           (java.time.temporal ChronoUnit)))

(def styles
  "The invoice styles to choose from; the first is the default."
  ["fresh" "classic" "bold"])

(def ^:private config-defaults
  {:email "" :tax-id "" :payment "" :note "" :logo nil :style "fresh" :lang "en" :due 14 :next-number 1})

(def ^:private logo-types #{"png" "jpg" "jpeg" "svg"})

(def ^:private max-logo-bytes (* 2 1024 1024))

(defn home-dir
  "Where kiwi keeps its data: KIWI_HOME, or ~/.kiwi."
  []
  (or (not-empty (System/getenv "KIWI_HOME"))
      (str (fs/path (fs/home) ".kiwi"))))

(defn- fail [& message]
  (throw (ex-info (str/join message) {})))

(defn- read-edn [file]
  (when (fs/exists? file)
    (try
      (edn/read-string (slurp (str file)))
      (catch Exception e
        (fail "Could not read " file ": " (ex-message e) ". Fix the file and try again.")))))

(defn- write-edn!
  "Replace the file in one step, so a crash never leaves half of it."
  [file data]
  (fs/create-dirs (fs/parent file))
  (let [draft (str file ".tmp")]
    (spit draft (with-out-str (pprint/pprint data)))
    (fs/move draft file {:replace-existing true :atomic-move true})))

(defn- required! [party who]
  (doseq [field [:name :address]]
    (when (str/blank? (field party))
      (fail who " needs a " (name field) "."))))

(defn- known-currency! [code]
  (when-not (currency/lookup code)
    (fail "Unknown currency: " code ". Use a code such as KES or USD."))
  code)

(defn- known-style! [style]
  (when-not (some #{style} styles)
    (fail "Unknown style: " style ". Choose one of " (str/join ", " styles) "."))
  style)

(defn- whole! [value label minimum maximum]
  (let [number (if (string? value) (parse-long (str/trim value)) value)]
    (when-not (and (int? number) (<= minimum number maximum))
      (fail label " must be a whole number from " minimum " to " maximum ", got: " value))
    number))

;; --- settings and clients

(defn- known-lang! [code]
  (when-not (some #(= code (first %)) lang/languages)
    (fail "Unknown language: " code ". Choose en or fr."))
  code)

(defn check-setting
  "The value to save for a setting, or an error saying what is wrong with it. Saves nothing."
  [field value]
  (case field
    :due (whole! value "Due days" 0 3650)
    :next-number (whole! value "The next invoice number" 1 999999)
    :style (known-style! value)
    :lang (known-lang! value)))

(defn load-config
  "Your details and defaults, or nil before the first `kiwi init`."
  [home]
  (some->> (read-edn (fs/path home "config.edn")) (merge config-defaults)))

(defn save-config!
  "Check and save your details and defaults."
  [home config]
  (let [config (merge config-defaults config)]
    (required! config "Your business")
    (known-currency! (:currency config))
    (doseq [field [:style :lang :due :next-number]]
      (check-setting field (field config)))
    (write-edn! (str (fs/path home "config.edn")) config)
    config))

(defn- config! [home]
  (or (load-config home)
      (fail "kiwi is not set up yet. Run: kiwi init")))

(defn clients
  "Every saved client."
  [home]
  (vec (read-edn (fs/path home "clients.edn"))))

(defn- client! [home id]
  (or (first (filter #(= id (:id %)) (clients home)))
      (fail "No client with id " (pr-str id) ". See: kiwi client list")))

(defn add-client!
  "Check and save a new client."
  [home {:keys [id] :as client}]
  (when-not (re-matches #"[a-z0-9-]+" (str id))
    (fail "A client id is lowercase letters, digits and hyphens, got: " (pr-str id)))
  (let [existing (clients home)]
    (when (some #(= id (:id %)) existing)
      (fail "There is already a client with id " id "."))
    (required! client "A client")
    (when (:currency client) (known-currency! (:currency client)))
    (when (:lang client) (known-lang! (:lang client)))
    (write-edn! (str (fs/path home "clients.edn")) (conj existing client))
    client))

;; --- logo

(defn- sha256 [^bytes content]
  (format "%064x" (BigInteger. 1 (.digest (MessageDigest/getInstance "SHA-256") content))))

(defn set-logo!
  "Keep a copy of your logo and use it from now on. Old copies stay, for old invoices."
  [home filename ^bytes content]
  (let [extension (str/lower-case (str (fs/extension filename)))]
    (when-not (logo-types extension)
      (fail "A logo must be a PNG, JPG or SVG file."))
    (when (> (alength content) max-logo-bytes)
      (fail "A logo must be 2 MB at most."))
    (let [config (config! home)
          logo (str "logos/" (sha256 content) "." extension)
          file (fs/path home logo)]
      (fs/create-dirs (fs/parent file))
      (fs/write-bytes file content)
      (save-config! home (assoc config :logo logo)))))

(defn remove-logo!
  "Go back to kiwi's logo."
  [home]
  (save-config! home (assoc (config! home) :logo nil)))

;; --- reading invoices

(def ^:private number-pattern #"INV-(\d{4})-(\d{3,})")

(defn- invoice-file [home number extension]
  (str (fs/path home "invoices" (str number "." extension))))

(defn- number-key [number]
  (mapv parse-long (rest (re-matches number-pattern number))))

(defn- used-numbers
  "Every [year sequence] that has a file, so no invoice or PDF is ever overwritten."
  [home]
  (let [dir (fs/path home "invoices")]
    (when (fs/exists? dir)
      (for [file (fs/list-dir dir)
            :let [[_ year n] (re-matches #"INV-(\d{4})-(\d{3,})\.(?:edn|pdf)" (fs/file-name file))]
            :when year]
        [(parse-long year) (parse-long n)]))))

(defn list-invoices
  "Every issued invoice, oldest number first."
  [home]
  (let [dir (fs/path home "invoices")]
    (if-not (fs/exists? dir)
      []
      (->> (fs/list-dir dir)
           (map str)
           (filter #(re-matches (re-pattern (str ".*/" number-pattern "\\.edn")) %))
           ;; an empty file is a number claimed by an invoice still being made
           (keep read-edn)
           (sort-by (comp number-key :number))
           vec))))

(defn- invoice! [home number]
  (or (when (re-matches number-pattern (str number))
        (read-edn (invoice-file home number "edn")))
      (fail "No invoice " number ". See: kiwi list")))

(defn pdf-path
  "The invoice's PDF, or nil when `number` is not an issued invoice."
  [home number]
  (when (re-matches number-pattern (str number))
    (let [file (invoice-file home number "pdf")]
      (when (fs/exists? file) file))))

(defn recent
  "What this client's last 2 invoices used, or nil. Voided invoices don't count."
  [home client-id]
  (let [invoices (->> (list-invoices home)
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

;; --- making invoices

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

(defn build-invoice
  "A checked invoice with its totals but no number yet. Saves nothing."
  [home {:keys [client-id items currency discount tax due po date note style payment] :as request} today]
  (let [config (config! home)
        client (client! home client-id)
        currency (known-currency! (or (not-empty currency)
                                      (:currency (recent home client-id))
                                      (:currency client)
                                      (:currency config)))
        items (if (seq items)
                (mapv checked-item items)
                (fail "An invoice needs at least one item."))
        discount-rate (rate discount "Discount")
        tax-rate (rate tax "Tax")
        issued (invoice-date date today)
        days (whole! (if (str/blank? (str due)) (:due config) due) "Due days" 0 3650)
        sums (money/totals items discount-rate tax-rate (:decimals (currency/lookup currency)))]
    (merge
     sums
     {:date (str issued)
      :due-date (str (.plusDays issued days))
      :currency currency
      :po (str/trim (str po))
      :void false
      :style (known-style! (or (not-empty style) (:style config)))
      :lang (known-lang! (or (not-empty (:lang request)) (:lang client) (:lang config)))
      :sender (select-keys config [:name :address :email :tax-id])
      :client (select-keys client [:id :name :address :email :tax-id])
      :discount-rate discount-rate
      :tax-rate tax-rate
      :payment (or payment (:payment config))
      :note (or note (:note config))
      :logo (:logo config)})))

(defn render-invoice!
  "Write an invoice's PDF to `out`. The logo is stored relative to kiwi's folder."
  [home invoice out]
  (pdf/render! (update invoice :logo #(some->> % (fs/path home) str)) out))

(defn- next-number [home year]
  (let [used (used-numbers home)
        this-year (keep (fn [[y n]] (when (= y year) n)) used)]
    (cond
      (seq this-year) (inc (apply max this-year))
      (empty? used) (:next-number (config! home))
      :else 1)))

(defn- claim-number!
  "Take the next free number by creating its file, so two invoices can never share one."
  [home year]
  (fs/create-dirs (fs/path home "invoices"))
  (let [number (format "INV-%d-%03d" year (next-number home year))]
    (try
      (fs/create-file (invoice-file home number "edn"))
      number
      (catch FileAlreadyExistsException _
        (claim-number! home year)))))

(defn issue!
  "Make the invoice: take a number, write the PDF and save. A failure leaves nothing behind."
  [home request today]
  (let [invoice (build-invoice home request today)
        number (claim-number! home (.getYear (LocalDate/parse (:date invoice))))
        invoice (assoc invoice :number number)]
    (try
      (render-invoice! home invoice (invoice-file home number "pdf"))
      (write-edn! (invoice-file home number "edn") invoice)
      invoice
      (catch Exception e
        (fs/delete-if-exists (invoice-file home number "edn"))
        (fs/delete-if-exists (invoice-file home number "pdf"))
        (throw e)))))

(defn void!
  "Keep the number, stamp the PDF VOID."
  [home number]
  (let [invoice (invoice! home number)]
    (when (:void invoice)
      (fail number " is already void."))
    (let [voided (assoc invoice :void true)]
      (render-invoice! home voided (invoice-file home number "pdf"))
      (write-edn! (invoice-file home number "edn") voided)
      voided)))

(defn edit-request
  "Everything needed to make this invoice again, as it was."
  [home number]
  (let [{:keys [client items currency discount-rate tax-rate date due-date po note style payment lang]}
        (invoice! home number)]
    {:client-id (:id client)
     :items (mapv #(select-keys % [:description :qty :unit :price]) items)
     :currency currency
     :discount discount-rate
     :tax tax-rate
     :due (.between ChronoUnit/DAYS (LocalDate/parse date) (LocalDate/parse due-date))
     :po po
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
