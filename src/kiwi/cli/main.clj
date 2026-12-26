(ns kiwi.cli.main
  "The `kiwi` command: it asks, shows and passes everything to the services."
  (:require [babashka.cli :as cli]
            [kiwi.cli.setup :as setup]
            [kiwi.cli.invoices :as commands]
            [kiwi.lib.paths :as paths]
            [kiwi.web.server :as web]
            [kiwi.lib.errors :refer [fail]]))

(def ^:private usage
  "🥝 kiwi: good-looking invoices, quickly.

  kiwi init                 set up your details
  kiwi client add <id>      add a client
  kiwi client list
  kiwi new                  make an invoice, question by question
  kiwi new <id> --item \"Consulting, 12h @ 80\" [--item ...]
       [--tax 16] [--discount 10] [--currency USD] [--due 30] [--date 2026-12-20]
       [--number A-7 | --no-number] [--po PO-77] [--note ...] [--payment ...] [--style fresh|classic|bold] [--lang en|fr]
  kiwi list
  kiwi copy <number>        same client and items, today's date
  kiwi void <number>        keep the number, stamp it VOID
  kiwi open <number>        open the PDF
  kiwi logo <file>          use your own logo (--remove for kiwi's)
  kiwi serve [--port 8080]  the same, in your browser (this computer only)")

(defn- serve! [home args]
  (let [port (get (:opts (cli/parse-args args {:spec {:port {:coerce :long}} :restrict true})) :port 8080)]
    (try
      (web/serve! home port)
      (catch java.net.BindException _
        (fail (str "Port " port " is taken. Try: kiwi serve --port " (inc port)))))))

(defn- dispatch! [[command & args] home]
  (case command
    (nil "help" "--help" "-h") (println usage)
    "init" (setup/init! home)
    "client" (case (first args)
               "add" (setup/add-client! home (second args))
               "list" (setup/list-clients home)
               (fail "Use: kiwi client add <id> or kiwi client list"))
    "new" (commands/new! home args)
    "list" (commands/list-all home)
    "copy" (commands/copy! home (first args))
    "void" (commands/void! home (first args))
    "open" (commands/open! home (first args))
    "logo" (setup/logo! home args)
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
  (System/exit (run args (paths/home-dir))))
