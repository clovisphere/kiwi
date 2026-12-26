(ns kiwi.web.views.settings
  "The logo and settings pages."
  (:require [clojure.string :as str]
            [kiwi.lib.lang :as lang]
            [kiwi.lib.payment :as payment]
            [kiwi.web.views.layout :refer [error-box input page post-button select textarea token-field]]
            [kiwi.web.views.options :refer [currency-options]]))

(defn logo-page
  "Upload your logo or go back to kiwi's."
  [{:keys [config token message status]}]
  (page (or status 200) "Logo"
        [:h1 "🖼️ Your logo"]
        (error-box message)
        [:p (if (:logo config)
              "Your own logo is on every new invoice."
              "New invoices show the kiwi logo. Add yours below (PNG, JPG or SVG, up to 2 MB).")]
        [:form#logo.narrow {:method "post" :action "/logo"}
         (token-field token)
         [:input {:type "file" :id "logo-file" :accept ".png,.jpg,.jpeg,.svg"}]
         [:input {:type "hidden" :name "logo-name"}]
         [:input {:type "hidden" :name "logo-data"}]
         [:button.primary "Use this logo"]]
        (post-button token "/logo?remove" "Use kiwi's logo instead")))

(defn settings-page
  "Your details and defaults."
  [{:keys [config token message status styles country]}]
  (page (or status 200) "Settings"
        [:h1 "⚙️ Settings"]
        (error-box message)
        [:form.narrow {:method "post" :action "/settings"}
         (token-field token)
         (input "Your or your business name" "name" (:name config))
         (textarea "Address" "address" (:address config) 3)
         (input "Email (optional)" "email" (:email config))
         (input "Tax ID (optional)" "tax-id" (:tax-id config))
         (select "Currency" "currency" (or (:currency config) (:suggested config)) (currency-options))
         (textarea "Payment details (title, then \"Label: value\" lines; blank line between methods)"
                   "payment" (:payment config) 7)
         (when (= "KE" country)
           [:fieldset
            [:legend "💳 Add an M-Pesa or bank block"]
            [:select#add-method {:name "add-method"}
             [:option {:value ""} "Nothing to add"]
             (for [{:keys [kind label fields]} payment/kinds]
               [:option {:value (name kind) :data-fields (str/join "|" fields)} label])]
            [:div#method-fields]])
         (textarea "Note on every invoice (optional)" "note" (:note config) 2)
         [:div.pair
          (input "Days until payment is due" "due" (str (:due config 14)))
          (input "Start the invoice count at" "next-number" (str (:next-number config 1)))]
         (select "Invoice language" "lang" (:lang config "en") lang/languages)
         (select "Style" "style" (:style config "fresh") (for [style styles] [style style]))
         [:button.primary "Save"]]))
