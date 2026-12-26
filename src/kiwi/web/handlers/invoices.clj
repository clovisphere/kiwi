(ns kiwi.web.handlers.invoices
  "Requests about invoices."
  (:require [babashka.fs :as fs]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [kiwi.service.clients :as clients]
            [kiwi.service.invoices :as invoices]
            [kiwi.service.settings :as settings]
            [kiwi.web.http :as http :refer [field]]
            [kiwi.web.views.invoices :as views]
            [kiwi.web.views.layout :as layout])
  (:import (java.time LocalDate)))

(defn- invoice-request
  "What the invoice form posted, as the core's request. Rows left empty are dropped."
  [params]
  (let [items (->> (map (fn [description qty unit price]
                          {:description description :qty qty :unit (not-empty unit) :price price})
                        (:item-description params) (:item-qty params)
                        (:item-unit params) (:item-price params))
                   (remove #(every? str/blank? [(:description %) (:qty %) (:price %)])))]
    (merge
     (into {} (for [k [:client-id :currency :discount :tax :due :po :date :style :lang :number]]
                [k (field params k)]))
     {:items (vec items)
      :no-number (= "on" (field params :no-number))}
     ;; browsers send textarea line breaks as CRLF
     (into {} (for [k [:note :payment] :when (contains? params k)]
                [k (str/replace (field params k) "\r\n" "\n")])))))

(defn index
  "Every invoice."
  [{:keys [home token]} & [message]]
  (views/list-page {:invoices (invoices/all home) :token token :message message}))

(defn- show-form
  "The invoice form with what it needs, or the page that must be filled in first."
  [{:keys [home token]} {:keys [values] :as form}]
  (let [config (settings/load-config home)
        everyone (clients/all home)
        client-id (or (not-empty (:client-id values)) (:id (first everyone)))
        client (first (filter #(= client-id (:id %)) everyone))]
    (cond
      (nil? config) (http/redirect "/settings")
      (empty? everyone) (http/redirect "/clients")
      :else (views/form-page (assoc form
                                    :token token :config config :clients everyone :client client
                                    :recent (when client (invoices/recent home client-id))
                                    :styles settings/styles)))))

(defn- new-form [values]
  {:title "➕ New invoice" :action "/invoices" :values values})

(defn- edit-form [number values]
  {:title (str "✏️ Edit " number) :action (str "/invoices/" number "/edit") :values values})

(defn new-page
  "An empty form, for the client named in the address if there is one."
  [{:keys [query-string] :as request}]
  (show-form request (new-form {:client-id (second (re-find #"client=([a-z0-9-]+)" (str query-string)))})))

(defn- submit
  "Run `save!` on the posted form; on a mistake, show the form again with what was typed."
  [{:keys [params] :as request} form save!]
  (let [posted (invoice-request params)]
    (try
      (save! posted)
      (http/redirect "/")
      (catch clojure.lang.ExceptionInfo e
        (if (:created (ex-data e))
          (index request (ex-message e))
          (show-form request (assoc form :values posted :message (ex-message e) :status 400)))))))

(defn create
  "Issue the posted invoice."
  [{:keys [home] :as request}]
  (submit request (new-form nil) #(invoices/issue! home % (LocalDate/now))))

(defn preview
  "The posted form as a PDF, without saving anything or using a number."
  [{:keys [home params]}]
  (try
    (let [invoice (invoices/build home (invoice-request params) (LocalDate/now))]
      (fs/with-temp-dir [dir {:prefix "kiwi-preview-"}]
        (let [out (str (fs/path dir "preview.pdf"))]
          (invoices/render! home (update invoice :number #(or % "PREVIEW")) out)
          (http/response 200 "application/pdf" (fs/read-all-bytes out)))))
    (catch clojure.lang.ExceptionInfo e
      (layout/page 400 "Preview" (layout/error-box (ex-message e))))))

(defn pdf
  "An issued invoice's PDF."
  [{:keys [home]} number]
  (if-let [file (invoices/pdf-path home number)]
    (http/response 200 "application/pdf" (io/file file))
    (http/not-found)))

(defn edit-page
  "The form filled with an invoice, to correct it."
  [{:keys [home] :as request} number]
  (show-form request (edit-form number (invoices/edit-request home number))))

(defn update!
  "Issue the corrected invoice and void the old one."
  [{:keys [home] :as request} number]
  (submit request (edit-form number nil) #(invoices/replace! home number % (LocalDate/now))))

(defn copy-page
  "The form filled with a copy of an invoice."
  [{:keys [home] :as request} number]
  (show-form request (assoc (new-form (invoices/copy-request home number)) :title (str "📄 Copy of " number))))

(defn void-page
  "Ask before voiding."
  [{:keys [home token]} number]
  (if (invoices/pdf-path home number)
    (views/void-page token number)
    (http/not-found)))

(defn void!
  "Void an invoice."
  [{:keys [home]} number]
  (invoices/void! home number)
  (http/redirect "/"))
