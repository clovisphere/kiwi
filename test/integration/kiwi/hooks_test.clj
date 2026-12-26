(ns kiwi.hooks-test
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.test :refer [deftest is]]))

(defn- passes? [& command]
  (zero? (:exit (apply process/sh {:out :string :err :string} command))))

(defn- branch-ok? [branch]
  (passes? ".githooks/branch-name" branch))

(defn- message-ok? [message]
  (let [file (str (fs/create-temp-file))]
    (spit file message)
    (passes? ".githooks/commit-msg" file)))

(defn- push-ok?
  "What git feeds pre-push when `local-sha` is pushed to the remote branch."
  [local-sha branch]
  (zero? (:exit (process/sh {:in (str "refs/heads/x " local-sha " refs/heads/" branch " 0000\n")
                             :out :string :err :string}
                            ".githooks/pre-push"))))

(deftest branch-names-follow-the-rule
  (doseq [branch ["development" "main" "feat/invoice-edit" "fix/pdf-logo" "experiment/figma"]]
    (is (branch-ok? branch) branch))
  (doseq [branch ["my-branch" "feature/x" "feat/Invoice" "feat/two words" "feat/" "feat/a--b"
                  (str "feat/" (apply str (repeat 50 "a")))]]
    (is (not (branch-ok? branch)) branch)))

(deftest commit-messages-are-conventional
  (doseq [message ["feat: add invoice edit" "fix(pdf)!: keep the logo in bounds\n\nBody."
                   "Merge branch 'development'" "# comment\nci: run the tests\n"]]
    (is (message-ok? message) message))
  (doseq [message ["added stuff" "feat add edit" "Feat: add edit" "fix: end with a period."
                   (str "docs: " (apply str (repeat 70 "a")))]]
    (is (not (message-ok? message)) message)))

(deftest pushing-a-badly-named-branch-is-refused
  (is (push-ok? "abc123" "feat/invoice-edit"))
  (is (not (push-ok? "abc123" "wip")))
  ;; deleting a badly named branch must stay possible
  (is (push-ok? "0000000000000000000000000000000000000000" "wip")))
