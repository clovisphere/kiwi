(ns kiwi.cli.prompt
  "Asking questions in the terminal."
  (:require [clojure.string :as str]
            [kiwi.lib.currency :as currency]
            [kiwi.lib.errors :refer [fail]]))

(defn- read-answer []
  (flush)
  (or (read-line) (fail "Input ended before the answers did. Nothing was saved.")))

(defn ask
  "Ask once. Enter returns `default`."
  ([label] (ask label ""))
  ([label default]
   (print (str label (when-not (str/blank? (str default)) (str " [" default "]")) ": "))
   (let [answer (str/trim (read-answer))]
     (if (str/blank? answer) (str default) answer))))

(defn ask-checked
  "Ask until `check` accepts the answer; `check` returns the value or throws."
  [label default check]
  (let [[ok value] (try
                     [true (check (ask label default))]
                     (catch clojure.lang.ExceptionInfo e
                       (when (str/starts-with? (ex-message e) "Input ended") (throw e))
                       (println (str "   ❌ " (ex-message e)))
                       [false nil]))]
    (if ok value (recur label default check))))

(defn ask-required
  "Ask until the answer is not blank."
  [label default]
  (ask-checked label default #(if (str/blank? %) (fail (str label " is needed.")) %)))

(defn ask-lines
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

(defn ask-required-lines
  "Like `ask-lines`, but something must be given."
  [label default]
  (let [text (ask-lines label default)]
    (if (str/blank? text)
      (do (println (str "   ❌ " label " is needed."))
          (recur label default))
      text)))

(defn ask-currency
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
