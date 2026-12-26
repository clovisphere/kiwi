(ns kiwi.web.server-test
  (:require [babashka.fs :as fs]
            [kiwi.service.clients :as clients]
            [kiwi.service.invoices :as invoices]
            [kiwi.service.settings :as settings]
            [kiwi.web.server :as server]
            [cheshire.core :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is use-fixtures]])
  (:import (java.io ByteArrayInputStream)
           (java.net URLEncoder)
           (java.util Base64)))

(def ^:dynamic *home* nil)

(use-fixtures :each
  (fn [test]
    (fs/with-temp-dir [dir {:prefix "kiwi-test-"}]
      (binding [*home* (str dir)]
        (settings/save-config! *home* {:name "Jane" :address "1 Sample Road" :currency "KES"})
        (clients/add! *home* {:id "acme" :name "<script>alert(1)</script>" :address "2 Demo Street"})
        (test)))))

(defn- encode [fields]
  (str/join "&" (for [[k v] fields
                      value (if (sequential? v) v [v])]
                  (str (URLEncoder/encode (name k) "UTF-8") "=" (URLEncoder/encode (str value) "UTF-8")))))

(defn- request
  [method uri & {:keys [fields host] :or {host "127.0.0.1:8080"}}]
  ((server/handler *home* 8080 "secret")
   {:request-method method
    :uri uri
    :headers {"host" host}
    :body (when fields (ByteArrayInputStream. (.getBytes (encode fields) "UTF-8")))}))

(defn- post [uri fields]
  (request :post uri :fields (merge {:token "secret"} fields)))

(def form {:client-id "acme" :currency "KES" :item-description ["Consulting" ""]
           :item-qty ["12" ""] :item-unit ["h" ""] :item-price ["80" ""]
           :discount "" :tax "" :due "" :po "" :date "" :note "" :payment "" :style "fresh"})

(defn- invoices []
  (invoices/all *home*))

(deftest every-page-opens
  (post "/invoices" form)
  (doseq [uri ["/" "/new" "/clients" "/logo" "/settings"
               "/invoices/ACME-261226-001/edit" "/invoices/ACME-261226-001/void"]]
    (let [uri (str/replace uri "ACME-261226-001" (:number (first (invoices))))]
      (is (= 200 (:status (request :get uri))) uri))))

(deftest another-sites-name-for-this-server-is-refused
  (is (= 403 (:status (request :get "/" :host "evil.example:8080"))))
  (is (= 200 (:status (request :get "/" :host "localhost:8080")))))

(deftest a-post-without-the-token-changes-nothing
  (is (= 403 (:status (request :post "/invoices" :fields form))))
  (is (= 403 (:status (request :post "/invoices" :fields (assoc form :token "guess")))))
  (is (empty? (invoices))))

(deftest creating-redirects-and-skips-blank-rows
  (let [response (post "/invoices" form)]
    (is (= 303 (:status response)))
    (is (= [1 960.00M] ((juxt (comp count :items) :total) (first (invoices)))))))

(deftest a-preview-is-a-pdf-that-uses-no-number
  (let [response (post "/preview" form)]
    (is (= "application/pdf" (get-in response [:headers "Content-Type"])))
    (is (= "%PDF" (String. (byte-array (take 4 (:body response))))))
    (is (empty? (invoices)))))

(deftest typed-names-are-shown-as-text
  (post "/invoices" form)
  (doseq [uri ["/" "/new" "/clients"]]
    (let [page (:body (request :get uri))]
      (is (not (str/includes? page "<script>alert")) uri)
      (is (str/includes? page "&lt;script&gt;alert") uri))))

(deftest a-mistake-keeps-what-was-typed
  (let [response (post "/invoices" (assoc form :item-qty ["lots" ""] :note "Keep <me>"))]
    (is (= 400 (:status response)))
    (is (str/includes? (:body response) "lots"))
    (is (str/includes? (:body response) "Keep &lt;me&gt;"))
    (is (str/includes? (:body response) "Expected a number"))
    (is (empty? (invoices)))))

(deftest editing-replaces-and-voids
  (post "/invoices" form)
  (let [old (:number (first (invoices)))]
    (is (str/includes? (:body (request :get (str "/invoices/" old "/edit"))) "Consulting"))
    (is (= 303 (:status (post (str "/invoices/" old "/edit") (assoc form :tax "16")))))
    (is (= [true false] (map :void (invoices))))))

(deftest copying-opens-the-form-and-voiding-marks
  (post "/invoices" form)
  (let [number (:number (first (invoices)))
        copied (post (str "/invoices/" number "/copy") {})]
    (is (= 200 (:status copied)))
    (is (str/includes? (:body copied) "Consulting"))
    (is (= 1 (count (invoices))))
    (is (= 303 (:status (post (str "/invoices/" number "/void") {}))))
    (is (:void (first (invoices))))))

(deftest only-issued-pdfs-are-served
  (post "/invoices" form)
  (let [number (:number (first (invoices)))]
    (is (= 200 (:status (request :get (str "/invoices/" number ".pdf")))))
    (is (= 404 (:status (request :get "/invoices/..%2Fconfig.pdf"))))
    (is (= 404 (:status (request :get "/invoices/../config.edn"))))
    (is (= 404 (:status (request :get "/invoices/ACME-990101-001.pdf"))))))

(deftest remembered-items-come-back-for-a-client
  (post "/invoices" form)
  (let [recent (json/parse-string (:body (request :get "/clients/acme/recent")) true)]
    (is (= "KES" (:currency recent)))
    (is (= [{:description "Consulting" :unit "h" :price "80" :currency "KES"}] (:items recent)))))

(deftest adding-a-client
  (is (= 303 (:status (post "/clients" {:id "b" :name "B" :address "Street" :email "" :tax-id "" :currency ""}))))
  (is (= 400 (:status (post "/clients" {:id "c" :name "C" :address "" :email "" :tax-id "" :currency ""}))))
  (is (= ["acme" "b"] (map :id (clients/all *home*)))))

(deftest saving-settings-can-add-an-mpesa-block
  (is (= 303 (:status (post "/settings" {:name "Jane" :address "1 Sample Road" :email "" :tax-id ""
                                         :currency "KES" :due "7" :style "bold" :lang "en" :note "" :next-number "5"
                                         :payment "" :add-method "paybill" :method-0 "123456" :method-1 "INV"}))))
  (is (= ["M-PESA\nPaybill: 123456\nAccount: INV" 7 "bold" 5]
         ((juxt :payment :due :style :next-number) (settings/load-config *home*)))))

(deftest a-logo-can-be-uploaded-and-the-wrong-file-is-refused
  (let [data (.encodeToString (Base64/getEncoder) (.getBytes "<svg xmlns='http://www.w3.org/2000/svg' width='9' height='9'/>"))]
    (is (= 303 (:status (post "/logo" {:logo-name "me.svg" :logo-data data}))))
    (is (:logo (settings/load-config *home*)))
    (is (= 400 (:status (post "/logo" {:logo-name "me.txt" :logo-data data}))))
    (is (= 303 (:status (post "/logo" {:remove "yes"}))))
    (is (nil? (:logo (settings/load-config *home*))))))

(deftest the-favicon-is-the-kiwi-logo
  (let [response (request :get "/favicon.svg")]
    (is (= "image/svg+xml" (get-in response [:headers "Content-Type"])))
    (is (= (slurp "assets/logo.svg") (slurp (:body response))))))

(deftest picking-a-french-client-switches-the-invoice-language
  (clients/add! *home* {:id "fr" :name "Société" :address "Kinshasa" :lang "fr"})
  (let [language #(:lang (json/parse-string (:body (request :get (str "/clients/" % "/recent"))) true))]
    (is (= ["fr" "en"] [(language "fr") (language "acme")]))))

(deftest pressing-enter-in-a-field-issues-nothing
  ;; a browser "presses" a form's first submit button on Enter, unless that button is disabled
  (let [page (:body (request :get "/new"))
        invoice-form (subs page (str/index-of page "id=\"invoice\""))]
    (is (str/includes? (re-find #"<button[^>]*type=\"submit\"[^>]*>" invoice-form) "disabled"))))

(deftest the-form-can-set-or-leave-off-the-number
  (post "/invoices" (assoc form :number "A-7"))
  (post "/invoices" (assoc form :no-number "on"))
  (is (= #{["A-7" false] [true true]}
         (set (map (fn [{:keys [number no-number]}]
                     [(if no-number (str/starts-with? number "ACME-") number) (boolean no-number)])
                   (invoices)))))
  (is (= 200 (:status (request :get "/invoices/A-7.pdf")))))
