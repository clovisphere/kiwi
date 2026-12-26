(ns kiwi.store.files
  "Kiwi's folder and the hand-editable EDN files in it."
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.pprint :as pprint]
            [kiwi.lib.errors :refer [fail]]))

(defn read-edn [file]
  (when (fs/exists? file)
    (try
      (edn/read-string (slurp (str file)))
      (catch Exception e
        (fail "Could not read " file ": " (ex-message e) ". Fix the file and try again.")))))

(defn write-edn!
  "Replace the file in one step, so a crash never leaves half of it."
  [file data]
  (fs/create-dirs (fs/parent file))
  (let [draft (str file ".tmp")]
    (spit draft (with-out-str (pprint/pprint data)))
    (fs/move draft file {:replace-existing true :atomic-move true})))
