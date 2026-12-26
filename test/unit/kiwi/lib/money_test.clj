(ns kiwi.lib.money-test
  (:require [clojure.test :refer [deftest is]]
            [kiwi.lib.money :as money]))

(deftest parses-items
  (is (= {:description "Design, review" :qty 12M :unit "h" :price 80M}
         (money/parse-item "Design, review, 12h @ 80")))
  (is (= {:description "Mail @ home" :qty 1M :unit nil :price 9.50M}
         (money/parse-item "Mail @ home, 1 @ 9.50"))))

(deftest rejects-bad-items
  ;; "8,000" must be refused, never read as 8
  (doseq [s ["x" "x, 0 @ 5" "x, -1 @ 5" "x, 1 @ -5" "x, a @ 5" ", 1 @ 5" "x, 1 @ 8,000" "x, 1e3 @ 5"]]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Expected" (money/parse-item s)) s)))

(deftest rounds-half-up
  (let [r (money/totals [{:qty 1.5M :price 0.33M}] 0M 16M 2)]
    (is (= [0.50M 0.08M 0.58M] ((juxt :subtotal :tax :total) r)))))

(deftest discount-comes-before-tax
  (let [r (money/totals [{:qty 1M :price 10000M}] 10M 16M 2)]
    (is (= [1000.00M 1440.00M 10440.00M] ((juxt :discount :tax :total) r)))))

(deftest decimals-follow-the-currency
  (is (= 101M (:total (money/totals [{:qty 1M :price 100.5M}] 0M 0M 0))))
  (is (= 0.335M (:total (money/totals [{:qty 1M :price 0.3345M}] 0M 0M 3)))))
