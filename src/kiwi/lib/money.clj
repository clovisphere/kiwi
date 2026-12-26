(ns kiwi.lib.money
  "Reading amounts and working out an invoice's totals, in exact decimals."
  (:require [clojure.string :as str])
  (:import (java.math RoundingMode)))

(defn parse-number
  "A plain non-negative decimal such as \"12\" or \"9.50\". Anything else throws."
  [s]
  (let [text (str/trim (str s))]
    (when-not (re-matches #"\d{1,12}(\.\d{1,6})?" text)
      (throw (ex-info (str "Expected a number such as 12 or 9.50, got: " s) {})))
    (bigdec text)))

(defn parse-item
  "Turns \"description, QTY[h] @ PRICE\" into an item. The split is at the last comma."
  [s]
  (let [[_ description figures] (re-matches #"(?s)(.*),([^,]*)" s)
        [_ qty unit price] (some->> figures
                                    (re-matches #"\s*(\d+(?:\.\d+)?)\s*(h)?\s*@\s*(\d+(?:\.\d+)?)\s*"))]
    (when-not (and qty (not (str/blank? description)) (pos? (bigdec qty)))
      (throw (ex-info (str "Expected \"description, QTY[h] @ PRICE\", got: " s) {})))
    {:description (str/trim description) :qty (bigdec qty) :unit unit :price (bigdec price)}))

(defn- rounded [amount decimals]
  (.setScale (bigdec amount) (int decimals) RoundingMode/HALF_UP))

(defn- percent [amount rate decimals]
  (rounded (.movePointLeft (bigdec (* amount rate)) 2) decimals))

(defn totals
  "Line totals, subtotal, discount, then tax on what is left, rounded half-up to `decimals`."
  [items discount-rate tax-rate decimals]
  (let [items (mapv (fn [{:keys [qty price] :as item}]
                      (assoc item :total (rounded (* qty price) decimals)))
                    items)
        subtotal (reduce + (rounded 0 decimals) (map :total items))
        discount (percent subtotal discount-rate decimals)
        tax (percent (- subtotal discount) tax-rate decimals)]
    {:items items :subtotal subtotal :discount discount :tax tax :total (+ (- subtotal discount) tax)}))
