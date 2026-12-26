(ns kiwi.cli
  "The `kiwi` command: it asks, shows and passes everything to the core."
  (:require [babashka.cli :as cli]
            [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]
            [kiwi.currency :as currency]
            [kiwi.lang]
            [kiwi.money :as money]
            [kiwi.payment :as payment]
            [kiwi.pdf :as pdf]
            [kiwi.store :as store]
            [kiwi.web :as web])
  (:import (java.time LocalDate)))

(def ^:private usage
  "🥝 kiwi: good-looking invoices, quickly.

  kiwi init                 set up your details
  kiwi client add <id>      add a client
  kiwi client list
  kiwi new                  make an invoice, question by question
  kiwi new <id> --item \"Consulting, 12h @ 80\" [--item ...]
       [--tax 16] [--discount 10] [--currency USD] [--due 30] [--date 2026-12-20]
       [--po PO-77] [--note ...] [--payment ...] [--style fresh|classic|bold] [--lang en|fr]
  kiwi list
  kiwi copy <number>        same client and items, today's date
  kiwi void <number>        keep the number, stamp it VOID
  kiwi open <number>        open the PDF
  kiwi logo <file>          use your own logo (--remove for kiwi's)
  kiwi serve [--port 8080]  the same, in your browser (this computer only)")

(defn- fail [message]
  (throw (ex-info message {})))

;; --- asking

(defn- read-answer []
  (flush)
  (or (read-line) (fail "Input ended before the answers did. Nothing was saved.")))

(defn- ask
  "Ask once. Enter returns `default`."
  ([label] (ask label ""))
  ([label default]
   (print (str label (when-not (str/blank? (str default)) (str " [" default "]")) ": "))
   (let [answer (str/trim (read-answer))]
     (if (str/blank? answer) (str default) answer))))

(defn- ask-checked
  "Ask until `check` accepts the answer; `check` returns the value or throws."
  [label default check]
  (let [[ok value] (try
                     [true (check (ask label default))]
                     (catch clojure.lang.ExceptionInfo e
                       (when (str/starts-with? (ex-message e) "Input ended") (throw e))
                       (println (str "   ❌ " (ex-message e)))
                       [false nil]))]
    (if ok value (recur label default check))))

(defn- ask-required [label default]
  (ask-checked label default #(if (str/blank? %) (fail (str label " is needed.")) %)))

(defn- ask-lines
  "Several lines, ended by an empty one. Enter straight away keeps `default`."
  [label default]
  (println (str label (if (str/blank? default)
                        " (empty line to finish):"
                        (str " (Enter keeps this):\n   " (str/replace default "\n" "\n   ")))))
  (loop [lines []]
    (print "   ")
    (let [line (str/trim (read-answer))]
      (cond
        (not (str/blank? line)) (recur (conj lines line))
        (seq lines) (str/join "\n" lines)
        :else (str default)))))

(defn- ask-required-lines [label default]
  (let [text (ask-lines label default)]
    (if (str/blank? text)
      (do (println (str "   ❌ " label " is needed."))
          (recur label default))
      text)))

(defn- ask-currency
  "Pick a currency by code, or search by name and pick by number."
  [default]
  (let [answer (ask "💱 Currency (code, or part of a name)" default)
        code (str/upper-case answer)
        matches (when-not (str/blank? answer)
                  (filter #(str/includes? (str/lower-case (:name %)) (str/lower-case answer)) (currency/all)))]
    (cond
      (and (str/blank? answer) (str/blank? (str default))) (recur default)
      (currency/lookup code) code
      (seq matches) (do (doseq [[n {:keys [code name]}] (map-indexed vector matches)]
                          (println (format "   %d) %s  %s" (inc n) code name)))
                        (let [n (parse-long (ask "   Number"))]
                          (if (and n (<= 1 n (count matches)))
                            (:code (nth matches (dec n)))
                            (recur default))))
      :else (do (println "   ❌ No currency matches that.") (recur default)))))

;; --- init and clients

(defn- ask-method [{:keys [label fields kind]}]
  (println (str "   " label))
  (payment/block kind (doall (for [field fields] (ask (str "     " field))))))

(defn- ask-mpesa
  "Offer ready-made payment blocks, one or more."
  []
  (println "💳 How do you get paid? Pick one or more, e.g. 1,4")
  (doseq [[n {:keys [label]}] (map-indexed vector payment/kinds)]
    (println (format "   %d) %s" (inc n) label)))
  (println (format "   %d) Something else" (inc (count payment/kinds))))
  (let [choices (keep #(parse-long (str/trim %)) (str/split (ask "   Numbers") #","))]
    (->> (for [n choices]
           (if-let [method (get payment/kinds (dec n))]
             (ask-method method)
             (not-empty (ask-lines "   Payment details" ""))))
         (doall)
         (remove nil?)
         (str/join "\n\n"))))

(defn- ask-payment [current country]
  (cond
    (and (= "KE" country) (str/blank? current)) (ask-mpesa)
    :else (ask-lines "💳 Payment details (title, then \"Label: value\" lines)" current)))

(defn- init! [home]
  (let [config (store/load-config home)
        country (currency/system-country)]
    (println "🥝 Let's set up kiwi. Enter keeps what is in [brackets].")
    (let [answers {:name (ask-required "🏷️  Your or your business name" (:name config))
                   :address (ask-required-lines "📍 Address" (str (:address config)))
                   :email (ask "✉️  Email (optional)" (:email config))
                   :tax-id (ask "🧾 Tax ID (optional)" (:tax-id config))
                   :currency (ask-currency (or (:currency config) (currency/for-country country)))
                   :lang (ask-checked "🗣️  Invoice language (en, fr)" (:lang config "en")
                                      #(store/check-setting :lang (str/lower-case %)))
                   :payment (ask-payment (str (:payment config)) country)
                   :note (ask-lines "📝 Note on every invoice (optional)" (str (:note config)))}
          answers (assoc answers
                         :due (ask-checked "⏳ Days until payment is due" (:due config 14)
                                           #(store/check-setting :due %))
                         :style (ask-checked "🎨 Style (fresh, classic, bold)" (:style config "fresh")
                                             #(store/check-setting :style %))
                         :next-number (ask-checked "🔢 Next invoice number" (:next-number config 1)
                                                   #(store/check-setting :next-number %)))]
      (store/save-config! home (merge config answers))
      (println "✅ Saved. Next: kiwi client add <id>"))))

(defn- add-client! [home id]
  (when-not id (fail "Give the client a short id: kiwi client add acme"))
  (when (some #(= id (:id %)) (store/clients home))
    (fail (str "There is already a client with id " id ".")))
  (let [client {:id id
                :name (ask-required "🏷️  Client name" "")
                :address (ask-required-lines "📍 Address" "")
                :email (ask "✉️  Email (optional)")
                :tax-id (ask "🧾 Tax ID (optional)")
                :currency (ask-checked "💱 Their currency (optional)" ""
                                       #(let [code (str/upper-case %)]
                                          (cond
                                            (str/blank? code) nil
                                            (currency/lookup code) code
                                            :else (fail (str "Unknown currency: " %)))))
                :lang (ask-checked "🗣️  Their invoice language (en, fr; optional)" ""
                                   #(when-not (str/blank? %) (store/check-setting :lang (str/lower-case %))))}]
    (store/add-client! home client)
    (println (str "✅ Added " (:name client) ". Next: kiwi new " id))))

(defn- list-clients [home]
  (if-let [clients (seq (store/clients home))]
    (doseq [{:keys [id name]} clients]
      (println (format "👤 %-16s %s" id name)))
    (println "No clients yet. Try: kiwi client add <id>")))

;; --- invoices

(defn- created! [home {:keys [number] :as invoice}]
  (println (str "✅ Created " number " · " (:total (pdf/view invoice)) " → " (store/pdf-path home number))))

(defn- ask-client [home]
  (let [clients (vec (store/clients home))]
    (when (empty? clients)
      (fail "No clients yet. Add one first: kiwi client add <id>"))
    (doseq [[n {:keys [id name]}] (map-indexed vector clients)]
      (println (format "   %d) %s (%s)" (inc n) name id)))
    (ask-checked "👤 Client (number or id)" ""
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
  (ask-checked label ""
               (fn [answer]
                 (let [[_ number hours] (re-matches #"\s*(.*?)\s*(h?)\s*" answer)]
                   {:qty (positive number) :unit (or (not-empty hours) unit)}))))

(defn- ask-item
  "The next item, or nil when done."
  [remembered currency-code first?]
  (let [answer (ask (str "🛒 Item" (when (seq remembered) " (number or description)")
                         (when-not first? ", Enter to finish")))
        picked (some->> (parse-long answer) dec (get remembered))]
    (cond
      (and (str/blank? answer) first?) (do (println "   ❌ An invoice needs at least one item.")
                                           (recur remembered currency-code first?))
      (str/blank? answer) nil
      :else (let [{:keys [description unit price]} (or picked {:description answer})
                  quantity (ask-quantity (if (= "h" unit) "   Hours" "   Quantity (add h for hours)") unit)
                  known (when (= currency-code (:currency picked)) price)
                  price (ask-checked "   Price each" (if known (str known) "") money/parse-number)]
              (assoc quantity :description description :price price)))))

(defn- ask-rate [label last-rate]
  (ask-checked (str label " %" (when (and last-rate (pos? last-rate)) (str " (last time: " last-rate ")"))) ""
               #(if (or (str/blank? %) (<= (money/parse-number %) 100M))
                  %
                  (fail "It must be from 0 to 100."))))

(defn- guided-request
  "Ask for everything, starting from what was given as flags."
  [home client-id given]
  (let [config (or (store/load-config home) (fail "kiwi is not set up yet. Run: kiwi init"))
        client-id (or client-id (ask-client home))
        client (or (first (filter #(= client-id (:id %)) (store/clients home)))
                   (fail (str "No client with id " client-id ".")))
        recent (store/recent home client-id)
        code (ask-currency (or (:currency given) (:currency recent) (:currency client) (:currency config)))
        remembered (vec (:items recent))
        _ (when (seq remembered)
            (println "🧠 Used recently:")
            (doseq [[n {:keys [description price unit currency]}] (map-indexed vector remembered)]
              (println (format "   %d) %s   %s %s%s" (inc n) description currency price (if unit " /h" "")))))
        items (loop [items []]
                (if-let [item (ask-item remembered code (empty? items))]
                  (recur (conj items item))
                  items))
        discount (ask-rate "➖ Discount" (:discount-rate recent))
        tax (ask-rate "🏛️  Tax" (:tax-rate recent))
        due (ask-checked "⏳ Due in days" (:due config)
                         #(if (re-matches #"\d{1,4}" %) % (fail "Give a number of days.")))
        po (ask "📎 PO number (optional)")
        date (ask-checked "📅 Date" (or (:date given) (str (LocalDate/now)))
                          #(do (try (LocalDate/parse %)
                                    (catch java.time.format.DateTimeParseException _
                                      (fail "Use a date like 2026-12-26.")))
                               %))
        note (ask-lines "📝 Note (optional)" (str (or (:note given) (:note config))))
        payment (ask-lines "💳 Payment details" (str (or (:payment given) (:payment config))))]
    (merge given
           {:client-id client-id :currency code :items items :discount discount :tax tax
            :due due :po po :date date :note note :payment payment})))

(def ^:private new-options
  {:spec {:item {:coerce [:string]}
          :tax {:coerce :string}
          :discount {:coerce :string}
          :currency {:coerce :string}
          :due {:coerce :string}
          :date {:coerce :string}
          :po {:coerce :string}
          :note {:coerce :string}
          :payment {:coerce :string}
          :style {:coerce :string}
          :lang {:coerce :string}}
   :restrict true})

(defn- new! [home args]
  (let [{:keys [opts args]} (cli/parse-args args new-options)
        [client-id & extra] args
        given (cond-> (dissoc opts :item)
                (:currency opts) (update :currency str/upper-case))
        today (LocalDate/now)]
    (when extra
      (fail (str "Unexpected: " (str/join " " extra) ". Put each item in quotes after --item.")))
    (if (:item opts)
      (do (when-not client-id (fail "Say which client: kiwi new <id> --item ..."))
          (created! home (store/issue! home
                                       (assoc given :client-id client-id :items (map money/parse-item (:item opts)))
                                       today)))
      (created! home (store/issue! home (guided-request home client-id given) today)))))

(defn- list-invoices [home]
  (if-let [invoices (seq (store/list-invoices home))]
    (doseq [{:keys [number date client void] :as invoice} invoices]
      (println (format "🧾 %s  %s  %-28s %s%s"
                       number date (:name client) (:total (pdf/view invoice)) (if void "  VOID" ""))))
    (println "No invoices yet. Try: kiwi new")))

(defn- open! [home number]
  (let [pdf (or (store/pdf-path home number) (fail (str "No invoice " number ". See: kiwi list")))]
    (process/sh (if (fs/which "open") "open" "xdg-open") pdf)))

(defn- logo! [home args]
  (let [{:keys [opts args]} (cli/parse-args args {:spec {:remove {:coerce :boolean}} :restrict true})
        [file] args]
    (cond
      (:remove opts) (do (store/remove-logo! home)
                         (println "✅ Using kiwi's logo."))
      (not file) (fail "Give a file: kiwi logo ~/me/logo.png")
      (not (fs/regular-file? (fs/expand-home file))) (fail (str "No such file: " file))
      :else (let [path (fs/expand-home file)]
              (store/set-logo! home (fs/file-name path) (fs/read-all-bytes path))
              (println "✅ Your logo is on every new invoice.")))))

(defn- serve! [home args]
  (let [port (get (:opts (cli/parse-args args {:spec {:port {:coerce :long}} :restrict true})) :port 8080)]
    (try
      (web/serve! home port)
      (catch java.net.BindException _
        (fail (str "Port " port " is taken. Try: kiwi serve --port " (inc port)))))))

(defn- dispatch! [[command & args] home]
  (case command
    (nil "help" "--help" "-h") (println usage)
    "init" (init! home)
    "client" (case (first args)
               "add" (add-client! home (second args))
               "list" (list-clients home)
               (fail "Use: kiwi client add <id> or kiwi client list"))
    "new" (new! home args)
    "list" (list-invoices home)
    "copy" (created! home (store/issue! home (store/copy-request home (first args)) (LocalDate/now)))
    "void" (do (store/void! home (first args))
               (println (str "🚫 " (first args) " is now VOID.")))
    "open" (open! home (first args))
    "logo" (logo! home args)
    "serve" (serve! home args)
    (fail (str "Unknown command: " command ". Run: kiwi help"))))

(defn run
  "Run one command against the data in `home`. Returns the exit code."
  [args home]
  (try
    (dispatch! args home)
    0
    (catch Exception e
      (binding [*out* *err*]
        (println (str "❌ " (ex-message e))))
      1)))

(defn -main [& args]
  (System/exit (run args (store/home-dir))))
