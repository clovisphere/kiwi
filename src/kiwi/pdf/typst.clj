(ns kiwi.pdf.typst
  "Lays invoices out with the Typst program."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [cheshire.core :as json]
            [clojure.string :as str]
            [kiwi.lib.paths :refer [root]]
            [kiwi.pdf.view :refer [view]]))

(defn typst-bin
  "The Typst program to run."
  []
  (or (System/getenv "KIWI_TYPST") "typst"))

(defn- typst
  "Run `typst compile` with `args`, returning its exit code and messages."
  [& args]
  (try
    (apply process/sh {:out :string :err :string} (typst-bin) "compile" args)
    (catch java.io.IOException e
      (throw (ex-info "Typst was not found. Install it from https://typst.app, or run: mise install" {} e)))))

(defn- run-typst! [dir out]
  (let [result (typst "--root" dir
                      "--font-path" (str (fs/path root "fonts"))
                      "--ignore-system-fonts"
                      "--input" "data=/data.json"
                      (str (fs/path dir "invoice.typ")) out)]
    (when-not (zero? (:exit result))
      (throw (ex-info (str "Could not make the PDF:\n" (:err result)) {})))))

(defn picture?
  "Whether Typst can draw `content`, a picture of type `extension`."
  [extension ^bytes content]
  (fs/with-temp-dir [dir {:prefix "kiwi-logo-"}]
    (let [file (str "logo." extension)
          check (str (fs/path dir "check.typ"))]
      (fs/write-bytes (fs/path dir file) content)
      (spit check (str "#image(\"" file "\")"))
      (zero? (:exit (typst check (str (fs/path dir "check.pdf"))))))))

(defn compile!
  "Lay the invoice out into `out`, a .pdf path or a .png pattern containing {p}."
  [{:keys [style logo] :as invoice} out]
  (let [logo (or logo (str (fs/path root "assets" "logo.svg")))]
    (when-not (fs/exists? logo)
      (throw (ex-info (str "Logo not found: " logo) {})))
    (fs/with-temp-dir [dir {:prefix "kiwi-"}]
      (let [logo-name (str "logo." (str/lower-case (fs/extension logo)))]
        (fs/copy (fs/path root "templates" "common.typ") (fs/path dir "common.typ"))
        (fs/copy (fs/path root "templates" (str style ".typ")) (fs/path dir "invoice.typ"))
        (fs/copy logo (fs/path dir logo-name))
        (spit (str (fs/path dir "data.json"))
              (json/generate-string (assoc (view invoice) :logo logo-name)))
        (run-typst! (str dir) (str (fs/absolutize out)))))))

(defn render!
  "Write the invoice's PDF to `out-path` and return it. A failure leaves nothing behind."
  [invoice out-path]
  (fs/with-temp-dir [dir {:prefix "kiwi-out-"}]
    (let [draft (str (fs/path dir "invoice.pdf"))]
      (compile! invoice draft)
      (fs/create-dirs (fs/parent (fs/absolutize out-path)))
      (fs/move draft out-path {:replace-existing true})))
  (str out-path))
