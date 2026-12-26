(ns kiwi.lib.payment-test
  (:require [clojure.test :refer [deftest is]]
            [kiwi.lib.payment :as payment]))

(deftest builds-a-block-from-what-was-filled-in
  (is (= "M-PESA\nPaybill: 123456\nAccount: INV" (payment/block :paybill ["123456" "INV"])))
  (is (= "M-PESA Buy Goods\nTill: 55555" (payment/block :till ["55555"])))
  (is (= "Bank transfer\nBank: Example\nAccount no.: 01" (payment/block :bank ["Example" "" "01"]))))

(deftest a-method-with-nothing-filled-in-is-left-off
  (is (nil? (payment/block :paybill ["" " "]))))
