(ns kiwi.lib.paths
  "Where kiwi's own files are, such as its templates and fonts."
  (:require [babashka.fs :as fs]
            [clojure.java.io :as io]))

(def root
  "The folder kiwi is installed in, found from a file that is always on the classpath."
  (str (fs/parent (fs/parent (fs/path (.toURI (io/resource "currencies.edn")))))))

(defn home-dir
  "Where kiwi keeps its data: KIWI_HOME, or ~/.kiwi."
  []
  (or (not-empty (System/getenv "KIWI_HOME"))
      (str (fs/path (fs/home) ".kiwi"))))
