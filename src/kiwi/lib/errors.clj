(ns kiwi.lib.errors
  "Mistakes a person can fix. The command and the web page show the message as it is."
  (:require [clojure.string :as str]))

(defn fail
  "Stop with a message made of the given parts."
  [& message]
  (throw (ex-info (str/join message) {})))
