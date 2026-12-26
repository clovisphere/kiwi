(ns kiwi.currency
  "The currencies kiwi knows, and which one to suggest."
  (:require [clojure.edn :as edn]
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

(defn suggest
  "The currency code for a time zone, falling back to a region such as \"KE\". nil if neither says."
  [timezone region]
  (when-let [country (or (timezone-country timezone) region)]
    (get (:countries @data) country)))
