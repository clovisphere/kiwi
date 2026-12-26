(ns kiwi.cli.invoices
  "Commands for making and looking after invoices."
  (:require [babashka.cli :as cli]
            [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]
            [kiwi.cli.prompt :as prompt]
            [kiwi.lib.money :as money]
            [kiwi.pdf.view :as view]
            [kiwi.service.checks :as checks]
            [kiwi.service.clients :as clients]
            [kiwi.service.invoices :as invoices]
            [kiwi.service.settings :as settings]
            [kiwi.lib.errors :refer [fail]])
  (:import (java.time LocalDate)))

(defn- created! [home {:keys [number] :as invoice}]
  (println (str "✅ Created " number " · " (:total (view/view invoice)) " → " (invoices/pdf-path home number))))

(defn- ask-client [home]
  (let [clients (vec (clients/all home))]
    (when (empty? clients)
      (fail "No clients yet. Add one first: kiwi client add <id>"))
    (doseq [[n {:keys [id name]}] (map-indexed vector clients)]
      (println (format "   %d) %s (%s)" (inc n) name id)))
    (prompt/ask-checked "👤 Client (number or id)" ""
                        (fn [answer]
                          (or (some #(when (= answer (:id %)) answer) clients)
                              (:id (get clients (dec (or (parse-long answer) 0))))
                              (fail "No such client."))))))

(defn- positive [s]
  (let [number (money/parse-number s)]
    (if (pos? number) number (fail "It must be more than zero."))))

(defn- ask-quantity
  "A quantity, with an optional h for hours."
  [label unit]
  (prompt/ask-checked label ""
                      (fn [answer]
                        (let [[_ number hours] (re-matches #"\s*(.*?)\s*(h?)\s*" answer)]
                          {:qty (positive number) :unit (or (not-empty hours) unit)}))))

(defn- ask-item
  "The next item, or nil when done."
  [remembered currency-code first?]
  (let [answer (prompt/ask (str "🛒 Item" (when (seq remembered) " (number or description)")
                                (when-not first? ", Enter to finish")))
        picked (some->> (parse-long answer) dec (get remembered))]
    (cond
      (and (str/blank? answer) first?) (do (println "   ❌ An invoice needs at least one item.")
                                           (recur remembered currency-code first?))
      (str/blank? answer) nil
      :else (let [{:keys [description unit price]} (or picked {:description answer})
                  quantity (ask-quantity (if (= "h" unit) "   Hours" "   Quantity (add h for hours)") unit)
                  known (when (= currency-code (:currency picked)) price)
                  price (prompt/ask-checked "   Price each" (if known (str known) "") money/parse-number)]
              (assoc quantity :description description :price price)))))

(defn- ask-rate [label given last-rate]
  (prompt/ask-checked (str label " %" (when (and last-rate (pos? last-rate)) (str " (last time: " last-rate ")"))) (str given)
                      #(if (or (str/blank? %) (<= (money/parse-number %) 100M))
                         %
                         (fail "It must be from 0 to 100."))))

(defn- guided-request
  "Ask for everything, starting from what was given as flags."
  [home client-id given]
  (let [config (or (settings/load-config home) (fail "kiwi is not set up yet. Run: kiwi init"))
        client-id (or client-id (ask-client home))
        client (or (first (filter #(= client-id (:id %)) (clients/all home)))
                   (fail (str "No client with id " client-id ".")))
        recent (invoices/recent home client-id)
        code (prompt/ask-currency (or (:currency given) (:currency recent) (:currency client) (:currency config)))
        remembered (vec (:items recent))
        _ (when (seq remembered)
            (println "🧠 Used recently:")
            (doseq [[n {:keys [description price unit currency]}] (map-indexed vector remembered)]
              (println (format "   %d) %s   %s %s%s" (inc n) description currency price (if unit " /h" "")))))
        items (loop [items []]
                (if-let [item (ask-item remembered code (empty? items))]
                  (recur (conj items item))
                  items))
        discount (ask-rate "➖ Discount" (:discount given) (:discount-rate recent))
        tax (ask-rate "🏛️  Tax" (:tax given) (:tax-rate recent))
        due (prompt/ask-checked "⏳ Due in days" (or (:due given) (:due config))
                                #(if (re-matches #"\d{1,4}" %) % (fail "Give a number of days.")))
        po (prompt/ask "📎 PO number (optional)" (str (:po given)))
        date (prompt/ask-checked "📅 Date" (or (:date given) (str (LocalDate/now)))
                                 #(do (try (LocalDate/parse %)
                                           (catch java.time.format.DateTimeParseException _
                                             (fail "Use a date like 2026-12-26.")))
                                      %))
        answer (prompt/ask-checked "🔢 Invoice number (Enter for the usual, none to leave it off)"
                                   (str (if (:no-number given) "none" (:number given)))
                                   #(if (= "none" %) % (or (checks/own-number! %) "")))
        note (prompt/ask-lines "📝 Note (optional)" (str (or (:note given) (:note config))))
        payment (prompt/ask-lines "💳 Payment details" (str (or (:payment given) (:payment config))))]
    (merge given
           {:client-id client-id :currency code :items items :discount discount :tax tax
            :due due :po po :date date :note note :payment payment
            :number (when-not (= "none" answer) answer)
            :no-number (= "none" answer)})))

(def ^:private new-options
  {:spec {:item {:coerce [:string]}
          :tax {:coerce :string}
          :discount {:coerce :string}
          :currency {:coerce :string}
          :due {:coerce :string}
          :date {:coerce :string}
          :po {:coerce :string}
          :number {:coerce :string}
          :no-number {:coerce :boolean}
          :note {:coerce :string}
          :payment {:coerce :string}
          :style {:coerce :string}
          :lang {:coerce :string}}
   :restrict true})

(defn new!
  "Make an invoice from flags, or by asking."
  [home args]
  (let [{:keys [opts args]} (cli/parse-args args new-options)
        [client-id & extra] args
        given (cond-> (dissoc opts :item)
                (:currency opts) (update :currency str/upper-case))
        today (LocalDate/now)]
    (when extra
      (fail (str "Unexpected: " (str/join " " extra) ". Put each item in quotes after --item.")))
    (if (:item opts)
      (do (when-not client-id (fail "Say which client: kiwi new <id> --item ..."))
          (created! home (invoices/issue! home
                                          (assoc given :client-id client-id :items (map money/parse-item (:item opts)))
                                          today)))
      (created! home (invoices/issue! home (guided-request home client-id given) today)))))

(defn list-all
  "Print every invoice."
  [home]
  (if-let [invoices (seq (invoices/all home))]
    (doseq [{:keys [number date client void] :as invoice} invoices]
      (println (format "🧾 %-22s  %s  %-28s %s%s"
                       number date (:name client) (:total (view/view invoice)) (if void "  VOID" ""))))
    (println "No invoices yet. Try: kiwi new")))

(defn open!
  "Open an invoice's PDF."
  [home number]
  (let [pdf (or (invoices/pdf-path home number) (fail (str "No invoice " number ". See: kiwi list")))]
    (process/sh (if (fs/which "open") "open" "xdg-open") pdf)))

(defn copy!
  "Issue the same invoice again, dated today."
  [home number]
  (created! home (invoices/issue! home (invoices/copy-request home number) (LocalDate/now))))

(defn void!
  "Void an invoice and say so."
  [home number]
  (invoices/void! home number)
  (println (str "🚫 " number " is now VOID.")))
