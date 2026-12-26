(ns kiwi.lib.currency-test
  (:require [clojure.test :refer [deftest is]]
            [kiwi.lib.currency :as currency]))

(deftest knows-each-currencys-decimals
  (is (= 2 (:decimals (currency/lookup "KES"))))
  (is (= 0 (:decimals (currency/lookup "UGX"))))
  (is (= 3 (:decimals (currency/lookup "KWD"))))
  (is (nil? (currency/lookup "ZZZ"))))

(deftest suggests-currency
  (is (= "KES" (currency/suggest "Africa/Nairobi" nil)))
  (is (= "UGX" (currency/suggest nil "UG")))
  (is (= "KES" (currency/suggest "Etc/UTC" "KE")))
  (is (nil? (currency/suggest "Etc/UTC" nil))))
