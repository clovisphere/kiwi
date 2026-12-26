(ns kiwi.web.handlers.clients
  "Requests about clients."
  (:require [cheshire.core :as json]
            [kiwi.service.clients :as clients]
            [kiwi.service.invoices :as invoices]
            [kiwi.service.settings :as settings]
            [kiwi.web.http :as http]
            [kiwi.web.views.clients :as views]))

(defn index
  "Every client, with a form to add one."
  [{:keys [home token]} & [problem]]
  (views/clients-page (assoc problem :clients (clients/all home) :token token)))

(defn create
  "Add the posted client."
  [{:keys [home params] :as request}]
  (let [client (into {} (for [k [:id :name :address :email :tax-id :currency :lang]]
                          [k (http/text params k)]))]
    (try
      (clients/add! home (-> client (update :currency not-empty) (update :lang not-empty)))
      (http/redirect "/clients")
      (catch clojure.lang.ExceptionInfo e
        (index request {:message (ex-message e) :status 400 :values client})))))

(defn recent
  "What the form fills in when a client is picked."
  [{:keys [home]} client-id]
  (let [recent (invoices/recent home client-id)
        client (first (filter #(= client-id (:id %)) (clients/all home)))
        config (settings/load-config home)]
    (http/response 200 "application/json"
                   (json/generate-string
                    {:currency (or (:currency recent)
                                   (:currency client)
                                   (:currency config))
                     :lang (or (:lang client) (:lang config))
                     :items (for [item (:items recent)]
                              (update item :price str))}))))
