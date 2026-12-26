(ns kiwi.lib.currency
  "The currencies kiwi knows, and which one to suggest."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def ^:private data
  (delay (edn/read-string (slurp (io/resource "currencies.edn")))))

(defn all
  "Every currency as {:code :name :decimals}, sorted by code."
  []
  (:currencies @data))

(defn lookup
  "The currency with this code, or nil."
  [code]
  (first (filter #(= code (:code %)) (all))))

(defn- timezone-country [timezone]
  (let [zones (io/file "/usr/share/zoneinfo/zone.tab")]
    (when (and timezone (.exists zones))
      (some (fn [line]
              (let [[country _ zone] (str/split line #"\t")]
                (when (= zone timezone) country)))
            (str/split-lines (slurp zones))))))

(defn- country [timezone region]
  (or (timezone-country timezone) region))

(defn suggest
  "The currency code for a time zone, falling back to a region such as \"KE\". nil if neither says."
  [timezone region]
  (get (:countries @data) (country timezone region)))

(defn- system-timezone []
  (some-> (try (str (fs/real-path "/etc/localtime")) (catch Exception _ nil))
          (str/split #"zoneinfo(\.default)?/")
          second))

(defn- system-region
  "The country in the Mac's region setting, else in LANG, such as \"KE\"."
  []
  (let [apple (try (:out (process/sh {:out :string :err :string} "defaults" "read" "-g" "AppleLocale"))
                   (catch java.io.IOException _ nil))
        locale (or (not-empty (str apple)) (System/getenv "LANG") "")]
    (or (some-> (re-find #"@rg=([a-z]{2})" locale) second str/upper-case)
        (second (re-find #"_([A-Z]{2})" locale)))))

(defn system-country
  "The country this computer seems to be in, worked out offline. nil when it can't tell."
  []
  (country (system-timezone) (system-region)))

(defn for-country
  "The currency code used in a country such as \"KE\"."
  [code]
  (get (:countries @data) code))
