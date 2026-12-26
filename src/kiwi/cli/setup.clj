(ns kiwi.cli.setup
  "Commands for your details, clients and logo."
  (:require [babashka.cli :as cli]
            [babashka.fs :as fs]
            [clojure.string :as str]
            [kiwi.cli.prompt :as prompt]
            [kiwi.lib.currency :as currency]
            [kiwi.lib.payment :as payment]
            [kiwi.service.clients :as clients]
            [kiwi.service.settings :as settings]
            [kiwi.lib.errors :refer [fail]])
  (:import (java.time LocalDate)))

(defn- ask-method [{:keys [label fields kind]}]
  (println (str "   " label))
  (payment/block kind (doall (for [field fields] (prompt/ask (str "     " field))))))

(defn- ask-mpesa
  "Offer ready-made payment blocks, one or more."
  []
  (println "💳 How do you get paid? Pick one or more, e.g. 1,4")
  (doseq [[n {:keys [label]}] (map-indexed vector payment/kinds)]
    (println (format "   %d) %s" (inc n) label)))
  (println (format "   %d) Something else" (inc (count payment/kinds))))
  (let [choices (keep #(parse-long (str/trim %)) (str/split (prompt/ask "   Numbers") #","))]
    (->> (for [n choices]
           (if-let [method (get payment/kinds (dec n))]
             (ask-method method)
             (not-empty (prompt/ask-lines "   Payment details" ""))))
         (doall)
         (remove nil?)
         (str/join "\n\n"))))

(defn- ask-payment [current country]
  (cond
    (and (= "KE" country) (str/blank? current)) (ask-mpesa)
    :else (prompt/ask-lines "💳 Payment details (title, then \"Label: value\" lines)" current)))

(defn init!
  "Ask for your details, keeping what is already there on Enter."
  [home]
  (let [config (settings/load-config home)
        country (currency/system-country)]
    (println "🥝 Let's set up kiwi. Enter keeps what is in [brackets].")
    (let [answers {:name (prompt/ask-required "🏷️  Your or your business name" (:name config))
                   :address (prompt/ask-required-lines "📍 Address" (str (:address config)))
                   :email (prompt/ask "✉️  Email (optional)" (:email config))
                   :tax-id (prompt/ask "🧾 Tax ID (optional)" (:tax-id config))
                   :currency (prompt/ask-currency (or (:currency config) (currency/for-country country)))
                   :lang (prompt/ask-checked "🗣️  Invoice language (en, fr)" (:lang config "en")
                                             #(settings/check-setting :lang (str/lower-case %)))
                   :payment (ask-payment (str (:payment config)) country)
                   :note (prompt/ask-lines "📝 Note on every invoice (optional)" (str (:note config)))}
          answers (assoc answers
                         :due (prompt/ask-checked "⏳ Days until payment is due" (:due config 14)
                                                  #(settings/check-setting :due %))
                         :style (prompt/ask-checked "🎨 Style (fresh, classic, bold)" (:style config "fresh")
                                                    #(settings/check-setting :style %))
                         :next-number (prompt/ask-checked "🔢 Next invoice number" (settings/next-number home (LocalDate/now))
                                                          #(settings/check-setting :next-number %)))]
      (settings/save-config! home (merge config answers))
      (println "✅ Saved. Next: kiwi client add <id>"))))

(defn add-client!
  "Ask for a new client."
  [home id]
  (when-not id (fail "Give the client a short id: kiwi client add acme"))
  (when (some #(= id (:id %)) (clients/all home))
    (fail (str "There is already a client with id " id ".")))
  (let [client {:id id
                :name (prompt/ask-required "🏷️  Client name" "")
                :address (prompt/ask-required-lines "📍 Address" "")
                :email (prompt/ask "✉️  Email (optional)")
                :tax-id (prompt/ask "🧾 Tax ID (optional)")
                :currency (prompt/ask-checked "💱 Their currency (optional)" ""
                                              #(let [code (str/upper-case %)]
                                                 (cond
                                                   (str/blank? code) nil
                                                   (currency/lookup code) code
                                                   :else (fail (str "Unknown currency: " %)))))
                :lang (prompt/ask-checked "🗣️  Their invoice language (en, fr; optional)" ""
                                          #(when-not (str/blank? %) (settings/check-setting :lang (str/lower-case %))))}]
    (clients/add! home client)
    (println (str "✅ Added " (:name client) ". Next: kiwi new " id))))

(defn list-clients
  "Print every client."
  [home]
  (if-let [clients (seq (clients/all home))]
    (doseq [{:keys [id name]} clients]
      (println (format "👤 %-16s %s" id name)))
    (println "No clients yet. Try: kiwi client add <id>")))

(defn logo!
  "Use your own logo, or go back to kiwi's."
  [home args]
  (let [{:keys [opts args]} (cli/parse-args args {:spec {:remove {:coerce :boolean}} :restrict true})
        [file] args]
    (cond
      (:remove opts) (do (settings/remove-logo! home)
                         (println "✅ Using kiwi's logo."))
      (not file) (fail "Give a file: kiwi logo ~/me/logo.png")
      (not (fs/regular-file? (fs/expand-home file))) (fail (str "No such file: " file))
      :else (let [path (fs/expand-home file)]
              (settings/set-logo! home (fs/file-name path) (fs/read-all-bytes path))
              (println "✅ Your logo is on every new invoice.")))))
