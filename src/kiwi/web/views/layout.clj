(ns kiwi.web.views.layout
  "The frame around every page, and the pieces pages are built from."
  (:require [clojure.java.io :as io]
            [hiccup2.core :as h]
            [kiwi.web.http :as http]))

(def ^:private assets
  (delay {:css (slurp (io/resource "web.css"))
          :js (slurp (io/resource "web.js"))}))

(defn page
  "A whole HTML page as a response. Hiccup escapes every value in `body`."
  [status title & body]
  (http/response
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

(defn error-box
  "What went wrong, if anything."
  [message]
  (when message [:p.error (str "❌ " message)]))

(defn token-field
  "The hidden proof that a form came from kiwi's own page."
  [token]
  [:input {:name "token" :type "hidden" :value token}])

(defn post-button
  "A link-like button that changes something."
  [token action label]
  [:form.inline {:method "post" :action action}
   (token-field token)
   [:button.link label]])

(defn input
  "A labelled text box."
  [label field-name value & [attributes]]
  [:label label [:input (merge {:name field-name :value value} attributes)]])

(defn textarea
  "A labelled box for several lines."
  [label field-name value rows]
  [:label label [:textarea {:name field-name :rows rows} value]])

(defn select
  "A labelled list of [value text] choices."
  [label field-name selected options]
  [:label label
   [:select {:name field-name}
    (for [[value text] options]
      [:option (cond-> {:value value} (= value selected) (assoc :selected true)) text])]])
