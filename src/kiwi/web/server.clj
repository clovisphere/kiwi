(ns kiwi.web.server
  "The local web server: who is let in, and starting it."
  (:require [kiwi.web.http :as http]
            [kiwi.web.routes :as routes]
            [kiwi.web.views.layout :as layout]
            [org.httpkit.server :as server]))

(defn handler
  "Requests in, responses out. Only this computer's own names are accepted, and every change
  needs the token that kiwi's own pages carry."
  [home port token]
  (let [hosts #{(str "127.0.0.1:" port) (str "localhost:" port)}]
    (fn [{:keys [request-method headers] :as request}]
      (try
        (let [params (when (= :post request-method) (http/form-params request))]
          (cond
            (not (hosts (get headers "host"))) (http/response 403 "text/plain" "Forbidden")
            (and (= :post request-method) (not= token (http/field params :token)))
            (http/response 403 "text/plain" "This page has expired. Reload it and try again.")
            :else (routes/route (assoc request :home home :token token :params params))))
        (catch Exception e
          (layout/page 500 "Something went wrong" (layout/error-box (ex-message e))))))))

(defn serve!
  "Serve the page on this computer only, until stopped."
  [home port]
  (server/run-server (handler home port (str (random-uuid))) {:ip "127.0.0.1" :port port})
  (println (str "🌐 kiwi is at http://127.0.0.1:" port " (Ctrl-C to stop)"))
  @(promise))
