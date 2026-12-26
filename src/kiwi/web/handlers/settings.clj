(ns kiwi.web.handlers.settings
  "Requests about your details and logo."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [kiwi.lib.currency :as currency]
            [kiwi.lib.paths :refer [root]]
            [kiwi.lib.payment :as payment]
            [kiwi.service.settings :as settings]
            [kiwi.web.http :as http :refer [field]]
            [kiwi.web.views.settings :as views])
  (:import (java.time LocalDate)
           (java.util Base64)))

(defn logo-page
  "The logo form."
  [{:keys [home token]} & [problem]]
  (views/logo-page (assoc problem :config (settings/load-config home) :token token)))

(defn save-logo
  "Keep the uploaded logo, or go back to kiwi's."
  [{:keys [home params query-string] :as request}]
  (try
    (if (= "remove" query-string)
      (settings/remove-logo! home)
      (let [content (try
                      (.decode (Base64/getDecoder) (field params :logo-data))
                      (catch IllegalArgumentException _
                        (throw (ex-info "The file did not arrive whole. Choose it again." {}))))]
        (when (and (zero? (alength content)) (not (:remove params)))
          (throw (ex-info "Choose a file first." {})))
        (if (:remove params)
          (settings/remove-logo! home)
          (settings/set-logo! home (field params :logo-name) content))))
    (http/redirect "/logo")
    (catch clojure.lang.ExceptionInfo e
      (logo-page request {:message (ex-message e) :status 400}))))

(defn settings-page
  "The settings form. `problem` carries a message and what was typed."
  [{:keys [home token]} & [{:keys [values] :as problem}]]
  (let [country (currency/system-country)
        config (merge (settings/load-config home)
                      {:next-number (settings/next-number home (LocalDate/now))}
                      values)]
    (views/settings-page (assoc problem
                                :config (assoc config :suggested (currency/for-country country))
                                :token token :styles settings/styles :country country))))

(defn save-settings
  "Save the posted details, adding a ready-made payment block if one was chosen."
  [{:keys [home params] :as request}]
  (let [values (into {} (for [k [:name :address :email :tax-id :currency :payment :note :style :lang :due :next-number]]
                          [k (http/text params k)]))
        kind (some-> (not-empty (field params :add-method)) keyword)
        added (when kind
                (payment/block kind (for [n (range 3)] (field params (keyword (str "method-" n))))))
        values (cond-> values
                 added (update :payment #(str/join "\n\n" (remove str/blank? [% added]))))]
    (try
      (settings/save-config! home (merge (settings/load-config home)
                                         values
                                         {:due (settings/check-setting :due (:due values))
                                          :next-number (settings/check-setting :next-number (:next-number values))}))
      (http/redirect "/settings")
      (catch clojure.lang.ExceptionInfo e
        (settings-page request {:message (ex-message e) :status 400 :values values})))))

(defn favicon
  "Kiwi's logo, for the browser tab."
  [_]
  (http/response 200 "image/svg+xml" (io/file root "assets" "logo.svg")))
