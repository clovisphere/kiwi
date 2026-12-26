(ns kiwi.web
  "The local web page. It reads forms, calls the core and renders HTML; the rules live in the core."
  (:require [babashka.fs :as fs]
            [cheshire.core :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [hiccup2.core :as h]
            [kiwi.currency :as currency]
            [kiwi.lang :as lang]
            [kiwi.payment :as payment]
            [kiwi.pdf :as pdf]
            [kiwi.store :as store]
            [org.httpkit.server :as server])
  (:import (java.net URLDecoder)
           (java.time LocalDate)
           (java.util Base64)))

(def ^:private root
  (str (fs/parent (fs/parent (fs/parent (fs/absolutize *file*))))))

(def ^:private assets
  (delay {:css (slurp (io/resource "web.css"))
          :js (slurp (io/resource "web.js"))}))

;; --- requests and responses

(defn- decode [s]
  (URLDecoder/decode s "UTF-8"))

(defn- form-params
  "The posted form as {name [values]}."
  [{:keys [body]}]
  (reduce (fn [params pair]
            (let [[k v] (str/split pair #"=" 2)]
              (update params (keyword (decode k)) (fnil conj []) (decode (or v "")))))
          {}
          (remove str/blank? (some-> body slurp (str/split #"&")))))

(defn- field [params k]
  (str (first (k params))))

(defn- response [status type body]
  {:status status
   :headers {"Content-Type" type "Cache-Control" "no-store" "X-Content-Type-Options" "nosniff"}
   :body body})

(defn- html [status title & body]
  (response
   status "text/html; charset=utf-8"
   (str "<!DOCTYPE html>"
        (h/html
         [:html {:lang "en"}
          [:head
           [:meta {:charset "utf-8"}]
           [:meta {:name "viewport" :content "width=device-width, initial-scale=1"}]
           [:title (str title " · kiwi")]
           [:link {:rel "icon" :href "/favicon.svg"}]
           [:style (h/raw (:css @assets))]]
          [:body
           [:header
            [:a.brand {:href "/"} [:img {:src "/favicon.svg" :alt ""}] "kiwi"]
            [:nav [:a {:href "/new"} "➕ New invoice"] [:a {:href "/clients"} "👤 Clients"]
             [:a {:href "/logo"} "🖼️ Logo"] [:a {:href "/settings"} "⚙️ Settings"]]]
           [:main body]
           [:script (h/raw (:js @assets))]]]))))

(defn- redirect [location]
  {:status 303 :headers {"Location" location} :body ""})

(defn- error-box [message]
  (when message [:p.error (str "❌ " message)]))

(defn- token-field [token]
  [:input {:name "token" :type "hidden" :value token}])

(defn- post-button [token action label]
  [:form.inline {:method "post" :action action}
   (token-field token)
   [:button.link label]])

(defn- input [label field-name value & [attributes]]
  [:label label [:input (merge {:name field-name :value value} attributes)]])

(defn- textarea [label field-name value rows]
  [:label label [:textarea {:name field-name :rows rows} value]])

(defn- select [label field-name selected options]
  [:label label
   [:select {:name field-name}
    (for [[value text] options]
      [:option (cond-> {:value value} (= value selected) (assoc :selected true)) text])]])

(defn- currency-options []
  (for [{:keys [code name]} (currency/all)]
    [code (str code " · " name)]))

;; --- pages

(defn- list-page [home token & [message]]
  (let [invoices (reverse (store/list-invoices home))]
    (html 200 "Invoices"
          (error-box message)
          [:h1 "🧾 Invoices"]
          (if (empty? invoices)
            [:p.muted "Nothing here yet. " [:a {:href "/new"} "Create your first invoice"] "."]
            [:table
             [:thead [:tr [:th "Number"] [:th "Date"] [:th "Client"] [:th.right "Total"] [:th ""]]]
             [:tbody
              (for [{:keys [number date client void] :as invoice} invoices]
                [:tr {:class (when void "void")}
                 [:td [:a {:href (str "/invoices/" number ".pdf") :target "_blank"} number]
                  (when void [:span.tag "VOID"])]
                 [:td date]
                 [:td (:name client)]
                 [:td.right (:total (pdf/view invoice))]
                 [:td.actions
                  (when-not void [:a {:href (str "/invoices/" number "/edit")} "Edit"])
                  (post-button token (str "/invoices/" number "/copy") "Copy")
                  (when-not void [:a {:href (str "/invoices/" number "/void")} "Void"])]])]]))))

(defn- item-row [{:keys [description qty unit price]}]
  [:div.item
   [:input {:name "item-description" :placeholder "Description" :value description}]
   [:input {:name "item-qty" :placeholder "Qty" :inputmode "decimal" :value (str qty)}]
   [:select {:name "item-unit"}
    [:option {:value ""} "units"]
    [:option (cond-> {:value "h"} (= unit "h") (assoc :selected true)) "hours"]]
   [:input {:name "item-price" :placeholder "Price" :inputmode "decimal" :value (str price)}]
   [:button {:type "button" :class "remove" :title "Remove"} "✕"]])

(defn- invoice-form
  "The one form for new, copy and edit. `values` holds what to show in it."
  [home token {:keys [title action values message status]}]
  (let [config (store/load-config home)
        clients (store/clients home)
        client-id (or (not-empty (:client-id values)) (:id (first clients)))
        client (first (filter #(= client-id (:id %)) clients))
        recent (when client (store/recent home client-id))
        selected (or (not-empty (:currency values)) (:currency recent) (:currency client) (:currency config))]
    (cond
      (nil? config) (redirect "/settings")
      (empty? clients) (redirect "/clients")
      :else
      (html (or status 200) title
            [:h1 title]
            (error-box message)
            [:div.editor
             [:form#invoice {:method "post" :action action}
              (token-field token)
              [:div.pair
               (select "Client" "client-id" client-id (for [{:keys [id name]} clients] [id name]))
               (select "Currency" "currency" selected (currency-options))]
              [:div#recent.recent
               (when recent
                 (list [:span "🧠 Used recently:"]
                       (for [{:keys [description unit price currency]} (:items recent)]
                         [:button {:type "button" :data-description description :data-unit (str unit)
                                   :data-price (str price) :data-currency currency}
                          (str description " · " currency " " price)])))]
              [:div#items (map item-row (or (seq (:items values)) [{}]))]
              [:button#add {:type "button"} "+ Add item"]
              [:div.pair
               (input (str "Discount %" (when (some-> (:discount-rate recent) pos?)
                                          (str " (last time: " (:discount-rate recent) ")")))
                      "discount" (str (:discount values)) {:inputmode "decimal" :placeholder "0"})
               (input (str "Tax %" (when (some-> (:tax-rate recent) pos?)
                                     (str " (last time: " (:tax-rate recent) ")")))
                      "tax" (str (:tax values)) {:inputmode "decimal" :placeholder "0"})]
              [:div.pair
               (input "Date" "date" (:date values) {:type "date"})
               (input "Due in days" "due" (str (:due values)) {:inputmode "numeric" :placeholder (:due config)})]
              [:div.pair
               (input "PO number (optional)" "po" (:po values))
               (select "Style" "style" (or (not-empty (:style values)) (:style config))
                       (for [style store/styles] [style style]))]
              (select "Invoice language" "lang"
                      (or (not-empty (:lang values)) (:lang client) (:lang config)) lang/languages)
              (textarea "Payment" "payment" (or (:payment values) (:payment config)) 5)
              (textarea "Notes" "note" (or (:note values) (:note config)) 2)
              [:div.buttons
               [:button.primary {:type "submit"} "✅ Create invoice"]
               [:button {:type "submit" :formaction "/preview" :formtarget "preview"} "👀 Preview"]]]
             [:iframe#preview {:name "preview" :title "Preview"}]]))))

(defn- void-page [home token number]
  (if (store/pdf-path home number)
    (html 200 "Void"
          [:h1 "🚫 Void " number "?"]
          [:p "The number is kept and the PDF is stamped VOID. This cannot be undone."]
          [:form {:method "post"}
           (token-field token)
           [:button.primary "Yes, void it"] " " [:a {:href "/"} "Keep it"]])
    (response 404 "text/plain" "Not found")))

(defn- clients-page [home token {:keys [message status values]}]
  (html (or status 200) "Clients"
        [:h1 "👤 Clients"]
        (error-box message)
        (when-let [clients (seq (store/clients home))]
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

(defn- logo-page [home token {:keys [message status]}]
  (html (or status 200) "Logo"
        [:h1 "🖼️ Your logo"]
        (error-box message)
        [:p (if (:logo (store/load-config home))
              "Your own logo is on every new invoice."
              "New invoices show the kiwi logo. Add yours below (PNG, JPG or SVG, up to 2 MB).")]
        [:form#logo.narrow {:method "post" :action "/logo"}
         (token-field token)
         [:input {:type "file" :id "logo-file" :accept ".png,.jpg,.jpeg,.svg"}]
         [:input {:type "hidden" :name "logo-name"}]
         [:input {:type "hidden" :name "logo-data"}]
         [:button.primary "Use this logo"]]
        (post-button token "/logo?remove" "Use kiwi's logo instead")))

(defn- settings-page [home token {:keys [message status values]}]
  (let [config (merge (store/load-config home) values)
        country (currency/system-country)]
    (html (or status 200) "Settings"
          [:h1 "⚙️ Settings"]
          (error-box message)
          [:form.narrow {:method "post" :action "/settings"}
           (token-field token)
           (input "Your or your business name" "name" (:name config))
           (textarea "Address" "address" (:address config) 3)
           (input "Email (optional)" "email" (:email config))
           (input "Tax ID (optional)" "tax-id" (:tax-id config))
           (select "Currency" "currency" (or (:currency config) (currency/for-country country)) (currency-options))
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
            (input "Next invoice number" "next-number" (str (:next-number config 1)))]
           (select "Invoice language" "lang" (:lang config "en") lang/languages)
           (select "Style" "style" (:style config "fresh") (for [style store/styles] [style style]))
           [:button.primary "Save"]])))

;; --- actions

(defn- invoice-request
  "What the invoice form posted, as the core's request. Rows left empty are dropped."
  [params]
  (let [items (->> (map (fn [description qty unit price]
                          {:description description :qty qty :unit (not-empty unit) :price price})
                        (:item-description params) (:item-qty params)
                        (:item-unit params) (:item-price params))
                   (remove #(every? str/blank? [(:description %) (:qty %) (:price %)])))]
    (merge
     (into {} (for [k [:client-id :currency :discount :tax :due :po :date :style :lang]]
                [k (field params k)]))
     {:items (vec items)}
     ;; browsers send textarea line breaks as CRLF
     (into {} (for [k [:note :payment] :when (contains? params k)]
                [k (str/replace (field params k) "\r\n" "\n")])))))

(defn- preview [home params]
  (let [invoice (store/build-invoice home (invoice-request params) (LocalDate/now))]
    (fs/with-temp-dir [dir {:prefix "kiwi-preview-"}]
      (let [out (str (fs/path dir "preview.pdf"))]
        (store/render-invoice! home (assoc invoice :number "PREVIEW") out)
        (response 200 "application/pdf" (fs/read-all-bytes out))))))

(defn- submit-invoice
  "Run `save!` on the posted form; on a mistake, show the form again with what was typed."
  [home token params title action save!]
  (let [request (invoice-request params)]
    (try
      (save! request)
      (redirect "/")
      (catch clojure.lang.ExceptionInfo e
        (if (:created (ex-data e))
          (list-page home token (ex-message e))
          (invoice-form home token {:title title :action action :values request
                                    :message (ex-message e) :status 400}))))))

(defn- add-client [home token params]
  (let [client (into {} (for [k [:id :name :address :email :tax-id :currency :lang]]
                          [k (str/trim (str/replace (field params k) "\r\n" "\n"))]))]
    (try
      (store/add-client! home (-> client (update :currency not-empty) (update :lang not-empty)))
      (redirect "/clients")
      (catch clojure.lang.ExceptionInfo e
        (clients-page home token {:message (ex-message e) :status 400 :values client})))))

(defn- save-logo [home token params]
  (try
    (if (or (:remove params) (contains? params :remove-logo))
      (store/remove-logo! home)
      (let [content (try
                      (.decode (Base64/getDecoder) (field params :logo-data))
                      (catch IllegalArgumentException _
                        (throw (ex-info "The file did not arrive whole. Choose it again." {}))))]
        (when (zero? (alength content))
          (throw (ex-info "Choose a file first." {})))
        (store/set-logo! home (field params :logo-name) content)))
    (redirect "/logo")
    (catch clojure.lang.ExceptionInfo e
      (logo-page home token {:message (ex-message e) :status 400}))))

(defn- save-settings [home token params]
  (let [values (into {} (for [k [:name :address :email :tax-id :currency :payment :note :style :lang :due :next-number]]
                          [k (str/trim (str/replace (field params k) "\r\n" "\n"))]))
        kind (some-> (not-empty (field params :add-method)) keyword)
        added (when kind
                (payment/block kind (for [n (range 3)] (field params (keyword (str "method-" n))))))
        values (cond-> values
                 added (update :payment #(str/join "\n\n" (remove str/blank? [% added]))))]
    (try
      (store/save-config! home (merge (store/load-config home)
                                      values
                                      {:due (store/check-setting :due (:due values))
                                       :next-number (store/check-setting :next-number (:next-number values))}))
      (redirect "/settings")
      (catch clojure.lang.ExceptionInfo e
        (settings-page home token {:message (ex-message e) :status 400 :values values})))))

(defn- recent-json [home client-id]
  (let [recent (store/recent home client-id)
        client (first (filter #(= client-id (:id %)) (store/clients home)))
        config (store/load-config home)]
    (response 200 "application/json"
              (json/generate-string
               {:currency (or (:currency recent)
                              (:currency client)
                              (:currency config))
                :lang (or (:lang client) (:lang config))
                :items (for [item (:items recent)]
                         (update item :price str))}))))

;; --- routing

(def ^:private number-route #"/invoices/(INV-\d{4}-\d{3,})(\.pdf|/edit|/copy|/void)")

(defn- invoice-route [home token method number action params]
  (let [today (LocalDate/now)]
    (case [method action]
      [:get ".pdf"] (if-let [file (store/pdf-path home number)]
                      (response 200 "application/pdf" (io/file file))
                      (response 404 "text/plain" "Not found"))
      [:get "/edit"] (invoice-form home token {:title (str "✏️ Edit " number)
                                               :action (str "/invoices/" number "/edit")
                                               :values (store/edit-request home number)})
      [:post "/edit"] (submit-invoice home token params (str "✏️ Edit " number) (str "/invoices/" number "/edit")
                                      #(store/replace! home number % today))
      [:post "/copy"] (invoice-form home token {:title (str "📄 Copy of " number)
                                                :action "/invoices"
                                                :values (store/copy-request home number)})
      [:get "/void"] (void-page home token number)
      [:post "/void"] (do (store/void! home number) (redirect "/"))
      (response 404 "text/plain" "Not found"))))

(defn- route [home token {:keys [request-method uri query-string]} params]
  (if-let [[_ number action] (re-matches number-route uri)]
    (invoice-route home token request-method number action params)
    (if-let [[_ client-id] (re-matches #"/clients/([a-z0-9-]+)/recent" uri)]
      (recent-json home client-id)
      (case [request-method uri]
        [:get "/"] (list-page home token)
        [:get "/new"] (invoice-form home token
                                    {:title "➕ New invoice" :action "/invoices"
                                     :values {:client-id (second (re-find #"client=([a-z0-9-]+)" (str query-string)))}})
        [:post "/invoices"] (submit-invoice home token params "➕ New invoice" "/invoices"
                                            #(store/issue! home % (LocalDate/now)))
        [:post "/preview"] (try (preview home params)
                                (catch clojure.lang.ExceptionInfo e
                                  (html 400 "Preview" (error-box (ex-message e)))))
        [:get "/clients"] (clients-page home token {})
        [:post "/clients"] (add-client home token params)
        [:get "/logo"] (logo-page home token {})
        [:post "/logo"] (save-logo home token (cond-> params
                                                (= "remove" query-string) (assoc :remove-logo [""])))
        [:get "/settings"] (settings-page home token {})
        [:post "/settings"] (save-settings home token params)
        [:get "/favicon.svg"] (response 200 "image/svg+xml" (io/file root "assets" "logo.svg"))
        (response 404 "text/plain" "Not found")))))

(defn handler
  "Requests in, responses out. Only this computer's own names are accepted, and every change
  needs the token that kiwi's own pages carry."
  [home port token]
  (let [hosts #{(str "127.0.0.1:" port) (str "localhost:" port)}]
    (fn [{:keys [request-method headers] :as request}]
      (try
        (let [params (when (= :post request-method) (form-params request))]
          (cond
            (not (hosts (get headers "host"))) (response 403 "text/plain" "Forbidden")
            (and (= :post request-method) (not= token (field params :token)))
            (response 403 "text/plain" "This page has expired. Reload it and try again.")
            :else (route home token request params)))
        (catch Exception e
          (html 500 "Something went wrong" (error-box (ex-message e))))))))

(defn serve!
  "Serve the page on this computer only, until stopped."
  [home port]
  (server/run-server (handler home port (str (random-uuid))) {:ip "127.0.0.1" :port port})
  (println (str "🌐 kiwi is at http://127.0.0.1:" port " (Ctrl-C to stop)"))
  @(promise))
