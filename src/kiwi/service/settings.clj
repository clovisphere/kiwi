(ns kiwi.service.settings
  "Your details, defaults and logo."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [kiwi.lib.errors :refer [fail]]
            [kiwi.service.checks :as checks]
            [kiwi.pdf.typst :as typst]
            [kiwi.store.files :as files]
            [kiwi.store.invoices :as store])
  (:import (java.security MessageDigest)
           (java.time LocalDate)))

(def styles
  "The invoice styles to choose from; the first is the default."
  ["fresh" "classic" "bold"])

(def ^:private config-defaults
  {:email "" :tax-id "" :payment "" :note "" :logo nil :style "fresh" :lang "en" :due 14 :next-number 1})

(def ^:private logo-types #{"png" "jpg" "jpeg" "svg"})

(def ^:private max-logo-bytes (* 2 1024 1024))

(defn known-style!
  "The style, or an error naming the choices."
  [style]
  (when-not (some #{style} styles)
    (fail "Unknown style: " style ". Choose one of " (str/join ", " styles) "."))
  style)

(defn check-setting
  "The value to save for a setting, or an error saying what is wrong with it. Saves nothing."
  [field value]
  (case field
    :due (checks/whole! value "Due days" 0 3650)
    :next-number (checks/whole! value "The next invoice number" 1 999999)
    :style (known-style! value)
    :lang (checks/known-lang! value)))

(defn load-config
  "Your details and defaults, or nil before the first `kiwi init`."
  [home]
  (some->> (files/read-edn (fs/path home "config.edn")) (merge config-defaults)))

(defn next-number
  "The sequence number your next invoice of this month will get."
  [home ^LocalDate today]
  (store/next-number home (subs (str today) 0 7) (:next-number (load-config home) 1)))

(defn- floor-to-keep
  "What to remember of a next number you typed. It only counts until it has been used."
  [home wanted today]
  (let [stored (:next-number (load-config home))
        upcoming (next-number home today)]
    (cond
      (or (= wanted stored) (not (store/numbered? home))) wanted
      ;; unchanged from what was shown, so nothing was asked for
      (= wanted upcoming) 1
      (< wanted upcoming) (fail "Numbers before " upcoming " are taken, so the next one cannot be " wanted ".")
      :else wanted)))

(defn save-config!
  "Check and save your details and defaults."
  ([home config]
   (save-config! home config (LocalDate/now)))
  ([home config today]
   (let [config (merge config-defaults config)]
     (checks/required! config "Your business")
     (checks/known-currency! (:currency config))
     (doseq [field [:style :lang :due :next-number]]
       (check-setting field (field config)))
     (let [config (update config :next-number #(floor-to-keep home % today))]
       (files/write-edn! (str (fs/path home "config.edn")) config)
       config))))

(defn number-used!
  "Forget the next number you asked for, now that an invoice has it."
  [home]
  (let [config (load-config home)]
    (when (> (:next-number config) 1)
      (files/write-edn! (str (fs/path home "config.edn")) (assoc config :next-number 1)))))

(defn config!
  "Your settings, or an error saying to run `kiwi init`."
  [home]
  (or (load-config home)
      (fail "kiwi is not set up yet. Run: kiwi init")))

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
    (when-not (typst/picture? extension content)
      (fail "That file is not a picture kiwi can use. Try another PNG, JPG or SVG."))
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
