(ns kiwi.web.views.options
  "The choices offered in more than one form."
  (:require [kiwi.lib.currency :as currency]))

(defn currency-options
  "Every currency as a [code text] choice."
  []
  (for [{:keys [code name]} (currency/all)]
    [code (str code " · " name)]))
