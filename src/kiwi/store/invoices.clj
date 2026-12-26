(ns kiwi.store.invoices
  "The files of issued invoices: an EDN and a PDF per number."
  (:require [babashka.fs :as fs]
            [kiwi.store.files :as files])
  (:import (java.nio.file FileAlreadyExistsException)))

(def ^:private number-pattern #"INV-(\d{4})-(\d{3,})")

(defn file
  "Where invoice `number` keeps its `extension` file."
  [home number extension]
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

(defn all
  "Every issued invoice, oldest number first."
  [home]
  (let [dir (fs/path home "invoices")]
    (if-not (fs/exists? dir)
      []
      (->> (fs/list-dir dir)
           (map str)
           (filter #(re-matches (re-pattern (str ".*/" number-pattern "\\.edn")) %))
           ;; an empty file is a number claimed by an invoice still being made
           (keep files/read-edn)
           (sort-by (comp number-key :number))
           vec))))

(defn find-one
  "The invoice with this number, or nil."
  [home number]
  (when (re-matches number-pattern (str number))
    (files/read-edn (file home number "edn"))))

(defn pdf-path
  "The invoice's PDF, or nil when `number` is not an issued invoice."
  [home number]
  (when (re-matches number-pattern (str number))
    (let [file (file home number "pdf")]
      (when (fs/exists? file) file))))

(defn save!
  "Keep an invoice's data."
  [home {:keys [number] :as invoice}]
  (files/write-edn! (file home number "edn") invoice))

(defn discard!
  "Release a claimed number after a failure."
  [home number]
  (fs/delete-if-exists (file home number "edn"))
  (fs/delete-if-exists (file home number "pdf")))

(defn numbered?
  "Whether any invoice has ever taken a number."
  [home]
  (boolean (seq (used-numbers home))))

(defn next-number
  "The number the next invoice of `year` gets: after the last one, or `at-least` if higher."
  [home year at-least]
  (let [this-year (keep (fn [[y n]] (when (= y year) n)) (used-numbers home))]
    (max at-least (inc (apply max 0 this-year)))))

(defn claim-number!
  "Take the next free number by creating its file, so two invoices can never share one.
  `at-least` is the lowest number you asked for."
  [home year at-least]
  (fs/create-dirs (fs/path home "invoices"))
  (let [number (format "INV-%d-%03d" year (next-number home year at-least))]
    (try
      (fs/create-file (file home number "edn"))
      number
      (catch FileAlreadyExistsException _
        (claim-number! home year at-least)))))
