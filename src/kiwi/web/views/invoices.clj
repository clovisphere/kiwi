(ns kiwi.web.views.invoices
  "The list of invoices, the invoice form and the void question."
  (:require [kiwi.lib.lang :as lang]
            [kiwi.pdf.view :as view]
            [kiwi.web.views.layout :refer [error-box input page post-button select textarea token-field]]
            [kiwi.web.views.options :refer [currency-options]]))

(defn list-page
  "Every invoice, newest first."
  [{:keys [invoices token message]}]
  (page 200 "Invoices"
        (error-box message)
        [:h1 "🧾 Invoices"]
        (if (empty? invoices)
          [:p.muted "Nothing here yet. " [:a {:href "/new"} "Create your first invoice"] "."]
          [:table
           [:thead [:tr [:th "Number"] [:th "Date"] [:th "Client"] [:th.right "Total"] [:th ""]]]
           [:tbody
            (for [{:keys [number date client void] :as invoice} (reverse invoices)]
              [:tr {:class (when void "void")}
               [:td [:a {:href (str "/invoices/" number ".pdf") :target "_blank"} number]
                (when void [:span.tag "VOID"])]
               [:td date]
               [:td (:name client)]
               [:td.right (:total (view/view invoice))]
               [:td.actions
                (when-not void [:a {:href (str "/invoices/" number "/edit")} "Edit"])
                (post-button token (str "/invoices/" number "/copy") "Copy")
                (when-not void [:a {:href (str "/invoices/" number "/void")} "Void"])]])]])))

(defn- item-row [{:keys [description qty unit price]}]
  [:div.item
   [:input {:name "item-description" :placeholder "Description" :value description}]
   [:input {:name "item-qty" :placeholder "Qty" :inputmode "decimal" :value (str qty)}]
   [:select {:name "item-unit"}
    [:option {:value ""} "units"]
    [:option (cond-> {:value "h"} (= unit "h") (assoc :selected true)) "hours"]]
   [:input {:name "item-price" :placeholder "Price" :inputmode "decimal" :value (str price)}]
   [:button {:type "button" :class "remove" :title "Remove"} "✕"]])

(defn form-page
  "The one form for new, copy and edit. `values` holds what to show in it."
  [{:keys [token title action values message status config clients client recent styles]}]
  (let [selected (or (not-empty (:currency values)) (:currency recent) (:currency client) (:currency config))]
    (page (or status 200) title
          [:h1 title]
          (error-box message)
          [:div.editor
           [:form#invoice {:method "post" :action action}
            (token-field token)
            ;; Enter in a field "presses" the first submit button; a disabled one does nothing
            [:button {:type "submit" :disabled true :hidden true :aria-hidden "true"}]
            [:div.pair
             (select "Client" "client-id" (:id client) (for [{:keys [id name]} clients] [id name]))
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
             (input "Invoice number" "number" (:number values) {:placeholder "Leave empty for the usual"})
             [:label "On the PDF"
              [:span [:input (cond-> {:type "checkbox" :name "no-number"}
                               (:no-number values) (assoc :checked true))]
               " Leave the number off"]]]
            [:div.pair
             (input "Date" "date" (:date values) {:type "date"})
             (input "Due in days" "due" (str (:due values)) {:inputmode "numeric" :placeholder (:due config)})]
            [:div.pair
             (input "PO number (optional)" "po" (:po values))
             (select "Style" "style" (or (not-empty (:style values)) (:style config))
                     (for [style styles] [style style]))]
            (select "Invoice language" "lang"
                    (or (not-empty (:lang values)) (:lang client) (:lang config)) lang/languages)
            (textarea "Payment" "payment" (or (:payment values) (:payment config)) 5)
            (textarea "Notes" "note" (or (:note values) (:note config)) 2)
            [:div.buttons
             [:button.primary {:type "submit"} "✅ Create invoice"]
             [:button {:type "submit" :formaction "/preview" :formtarget "preview"} "👀 Preview"]]]
           [:iframe#preview {:name "preview" :title "Preview"}]])))

(defn void-page
  "Ask before voiding."
  [token number]
  (page 200 "Void"
        [:h1 "🚫 Void " number "?"]
        [:p "The number is kept and the PDF is stamped VOID. This cannot be undone."]
        [:form {:method "post"}
         (token-field token)
         [:button.primary "Yes, void it"] " " [:a {:href "/"} "Keep it"]]))
