(ns kiwi.store.files
  "Kiwi's folder and the hand-editable EDN files in it."
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.pprint :as pprint]
            [kiwi.lib.errors :refer [fail]])
  (:import (java.io PushbackReader)))

(defn- only-form
  "The single piece of data in `file`, or nil when it is empty."
  [file]
  (with-open [in (PushbackReader. (io/reader (str file)))]
    (let [data (edn/read {:eof nil} in)]
      ;; anything left over means a bracket closed too early, and saving would drop it
      (when-not (= ::end (edn/read {:eof ::end} in))
        (throw (ex-info "there is more text after the end of the data" {})))
      data)))

(defn read-edn
  "The data in `file`, or nil when there is none. `shape?` says what kind of data it must be."
  ([file] (read-edn file map?))
  ([file shape?]
   (when (fs/exists? file)
     (try
       (let [data (only-form file)]
         (when-not (or (nil? data) (shape? data))
           (throw (ex-info "it does not hold the expected kind of data" {})))
         data)
       (catch Exception e
         (fail "Could not read " file ": " (ex-message e) ". Fix the file and try again."))))))

(defn write-edn!
  "Replace the file in one step, so a crash never leaves half of it."
  [file data]
  (fs/create-dirs (fs/parent file))
  (let [draft (str file "." (random-uuid) ".tmp")]
    (spit draft (with-out-str (pprint/pprint data)))
    (fs/move draft file {:replace-existing true :atomic-move true})))
