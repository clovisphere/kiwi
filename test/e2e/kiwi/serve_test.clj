(ns kiwi.serve-test
  "`kiwi serve` as its own process, driven over real HTTP."
  (:require [babashka.fs :as fs]
            [kiwi.service.clients :as clients]
            [kiwi.service.invoices :as invoices]
            [kiwi.service.settings :as settings]
            [babashka.http-client :as http]
            [babashka.process :as process]
            [clojure.test :refer [deftest is]])
  (:import (java.net ServerSocket)))

(defn- free-port []
  (with-open [socket (ServerSocket. 0)]
    (.getLocalPort socket)))

(defn- wait-for
  "Try until the server answers, giving up after 20 seconds."
  [url]
  (let [deadline (+ (System/currentTimeMillis) 20000)]
    (loop []
      (or (try (http/get url) (catch java.io.IOException _ nil))
          (if (< (System/currentTimeMillis) deadline)
            (do (Thread/sleep 100) (recur))
            (throw (ex-info (str "No answer from " url) {})))))))

(deftest create-and-download-an-invoice-in-the-browser
  (fs/with-temp-dir [dir {:prefix "kiwi-e2e-"}]
    (let [home (str dir)
          _ (settings/save-config! home {:name "Jane" :address "1 Sample Road" :currency "KES"})
          _ (clients/add! home {:id "acme" :name "Acme" :address "2 Demo Street"})
          port (free-port)
          base (str "http://127.0.0.1:" port)
          server (process/process {:extra-env {"KIWI_HOME" home} :out :string :err :string}
                                  "bin/kiwi" "serve" "--port" (str port))]
      (try
        (wait-for base)
        (let [page (:body (http/get (str base "/new")))
              token (second (re-find #"name=\"token\" type=\"hidden\" value=\"([^\"]+)\"" page))
              created (http/post (str base "/invoices")
                                 {:form-params {"token" token "client-id" "acme" "currency" "KES"
                                                "item-description" "Consulting" "item-qty" "2"
                                                "item-unit" "h" "item-price" "80"}})
              number (:number (first (invoices/all home)))
              pdf (http/get (str base "/invoices/" number ".pdf") {:as :bytes})]
          (is (= 200 (:status created)))
          (is (= "%PDF" (String. (byte-array (take 4 (:body pdf)))))))
        (finally
          (process/destroy-tree server))))))
