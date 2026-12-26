(ns kiwi.web.views.clients
  "The clients page."
  (:require [kiwi.lib.lang :as lang]
            [kiwi.web.views.layout :refer [error-box input page select textarea token-field]]
            [kiwi.web.views.options :refer [currency-options]]))

(defn clients-page
  "The clients and a form to add one."
  [{:keys [clients token message status values]}]
  (page (or status 200) "Clients"
        [:h1 "👤 Clients"]
        (error-box message)
        (when (seq clients)
          [:table
           [:tbody
            (for [{:keys [id name address]} clients]
              [:tr [:td [:strong name]] [:td.muted address] [:td [:a {:href (str "/new?client=" id)} "Invoice"]]])]])
        [:h2 "Add a client"]
        [:form.narrow {:method "post" :action "/clients"}
         (token-field token)
         (input "Short id (letters, digits, hyphens)" "id" (:id values))
         (input "Name" "name" (:name values))
         (textarea "Address" "address" (:address values) 3)
         (input "Email (optional)" "email" (:email values))
         (input "Tax ID (optional)" "tax-id" (:tax-id values))
         (select "Their currency (optional)" "currency" (str (:currency values))
                 (cons ["" "Use mine"] (currency-options)))
         (select "Their invoice language (optional)" "lang" (str (:lang values))
                 (cons ["" "Use mine"] lang/languages))
         [:button.primary "Add client"]]))
