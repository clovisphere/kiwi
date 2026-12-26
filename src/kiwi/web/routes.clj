(ns kiwi.web.routes
  "Which handler answers which address."
  (:require [kiwi.web.handlers.clients :as clients]
            [kiwi.web.handlers.invoices :as invoices]
            [kiwi.web.handlers.settings :as settings]
            [kiwi.web.http :as http]))

(def ^:private pages
  {[:get "/"] invoices/index
   [:get "/new"] invoices/new-page
   [:post "/invoices"] invoices/create
   [:post "/preview"] invoices/preview
   [:get "/clients"] clients/index
   [:post "/clients"] clients/create
   [:get "/logo"] settings/logo-page
   [:post "/logo"] settings/save-logo
   [:get "/settings"] settings/settings-page
   [:post "/settings"] settings/save-settings
   [:get "/favicon.svg"] settings/favicon})

(def ^:private number-route #"/invoices/(INV-\d{4}-\d{2}-\d{3,})(\.pdf|/edit|/copy|/void)")

(def ^:private invoice-pages
  {[:get ".pdf"] invoices/pdf
   [:get "/edit"] invoices/edit-page
   [:post "/edit"] invoices/update!
   [:post "/copy"] invoices/copy-page
   [:get "/void"] invoices/void-page
   [:post "/void"] invoices/void!})

(def ^:private client-route #"/clients/([a-z0-9-]+)/recent")

(defn route
  "Answer a request that has already been let in."
  [{:keys [request-method uri] :as request}]
  (if-let [[_ number action] (re-matches number-route uri)]
    (if-let [handler (invoice-pages [request-method action])]
      (handler request number)
      (http/not-found))
    (if-let [[_ client-id] (re-matches client-route uri)]
      (clients/recent request client-id)
      (if-let [handler (pages [request-method uri])]
        (handler request)
        (http/not-found)))))
