(ns kiwi.store.invoices
  "The files of issued invoices: an EDN and a PDF per number."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [kiwi.lib.errors :refer [fail]]
            [kiwi.store.files :as files])
  (:import (java.nio.file FileAlreadyExistsException)))

;; anything that is safe as a file name: ACME-261226-001, or a number you typed yourself
(def ^:private number-pattern #"[A-Za-z0-9][A-Za-z0-9._-]*")

(defn file
  "Where invoice `number` keeps its `extension` file."
  [home number extension]
  (str (fs/path home "invoices" (str number "." extension))))

(defn all
  "Every issued invoice, oldest date first."
  [home]
  (let [dir (fs/path home "invoices")]
    (if-not (fs/exists? dir)
      []
      (->> (fs/list-dir dir)
           (filter #(and (= "edn" (fs/extension %))
                         (re-matches number-pattern (fs/strip-ext (fs/file-name %)))))
           ;; an empty file is a number claimed by an invoice still being made
           (keep #(files/read-edn (str %)))
           (sort-by (juxt :date :number))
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

(defn- next-sequence
  "One after the client's last invoice of the month, or `at-least` if higher. Any file counts,
  so no invoice or PDF is ever overwritten."
  [home client-id date at-least]
  (let [month (str (str/upper-case client-id) "-" (subs date 2 4) (subs date 5 7))
        pattern (re-pattern (str month "\\d{2}-(\\d{3,})"))
        taken (for [file (fs/list-dir (fs/path home "invoices"))
                    :let [[_ n] (re-matches pattern (fs/strip-ext (fs/file-name file)))]
                    :when n]
                (parse-long n))]
    (max at-least (inc (apply max 0 taken)))))

(defn claim-own-number!
  "Take a number you typed, unless an invoice or a PDF already has it."
  [home number]
  (fs/create-dirs (fs/path home "invoices"))
  (let [taken! #(fail "There is already an invoice " number ".")]
    (when (fs/exists? (file home number "pdf"))
      (taken!))
    (try
      (fs/create-file (file home number "edn"))
      number
      (catch FileAlreadyExistsException _
        (taken!)))))

(defn claim-number!
  "Take the client's next free number by creating its file, so two invoices can never share
  one. `date` is the invoice's (\"2026-12-26\"); `at-least` is the lowest sequence you asked for."
  [home client-id date at-least]
  (fs/create-dirs (fs/path home "invoices"))
  (let [number (format "%s-%s-%03d"
                       (str/upper-case client-id)
                       (subs (str/replace date "-" "") 2)
                       (next-sequence home client-id date at-least))]
    (try
      (fs/create-file (file home number "edn"))
      number
      (catch FileAlreadyExistsException _
        (claim-number! home client-id date at-least)))))
