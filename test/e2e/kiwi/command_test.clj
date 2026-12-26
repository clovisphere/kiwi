(ns kiwi.command-test
  "bin/kiwi as a person runs it: from another folder, as its own process."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]))

(def kiwi (str (fs/absolutize "bin/kiwi")))

(defn- run [dir input & args]
  (apply process/sh {:dir dir
                     :in input
                     :extra-env {"KIWI_HOME" (str (fs/path dir "data"))}
                     :out :string
                     :err :string}
         kiwi args))

(deftest first-invoice-from-another-folder
  (fs/with-temp-dir [dir {:prefix "kiwi-e2e-"}]
    (let [dir (str dir)
          ;; Enter is enough for everything optional, whatever country this machine is in
          init (run dir (str "Jane\n1 Sample Road\n\n\n\nKES\n\n\n\n\n\n\n\n\n") "init")
          client (run dir "Acme\n2 Demo Street\n\n\n\n\n\n" "client" "add" "acme")
          created (run dir "" "new" "acme" "--item" "Consulting, 12h @ 80")
          listed (run dir "" "list")
          pdf (str/trim (second (str/split (:out created) #"→ ")))]
      (is (= [0 0 0 0] (map :exit [init client created listed])) (str (:err init) (:err created)))
      (is (= "%PDF" (subs (slurp pdf :encoding "ISO-8859-1") 0 4)))
      (is (str/includes? (:out listed) "KES 960.00")))))

(deftest a-mistake-gives-a-message-not-a-stack-trace
  (fs/with-temp-dir [dir {:prefix "kiwi-e2e-"}]
    (let [result (run (str dir) "" "new" "acme" "--item" "x, 1 @ 5")]
      (is (= 1 (:exit result)))
      (is (str/includes? (:err result) "kiwi init"))
      (is (not (re-find #"(?i)exception|\.clj:\d" (str (:out result) (:err result))))))))
