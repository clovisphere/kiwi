(ns kiwi.web.http
  "Reading requests and building responses."
  (:require [clojure.string :as str])
  (:import (java.net URLDecoder)))

(defn- decode [s]
  (URLDecoder/decode s "UTF-8"))

(defn form-params
  "The posted form as {name [values]}."
  [{:keys [body]}]
  (reduce (fn [params pair]
            (let [[k v] (str/split pair #"=" 2)]
              (update params (keyword (decode k)) (fnil conj []) (decode (or v "")))))
          {}
          (remove str/blank? (some-> body slurp (str/split #"&")))))

(defn field
  "The first value posted under `k`, or an empty string."
  [params k]
  (str (first (k params))))

(defn text
  "A posted field, trimmed, with the CRLF line breaks browsers send made plain."
  [params k]
  (str/trim (str/replace (field params k) "\r\n" "\n")))

(defn response
  "A reply that is never cached or guessed at."
  [status type body]
  {:status status
   :headers {"Content-Type" type "Cache-Control" "no-store" "X-Content-Type-Options" "nosniff"}
   :body body})

(defn not-found
  "Nothing is here."
  []
  (response 404 "text/plain" "Not found"))

(defn redirect
  "Send the browser on after a change."
  [location]
  {:status 303 :headers {"Location" location} :body ""})
