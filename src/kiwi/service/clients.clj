(ns kiwi.service.clients
  "The people and businesses you bill."
  (:require [babashka.fs :as fs]
            [kiwi.lib.errors :refer [fail]]
            [kiwi.service.checks :as checks]
            [kiwi.store.files :as files]))

(defn all
  "Every saved client."
  [home]
  (vec (files/read-edn (fs/path home "clients.edn") vector?)))

(defn find!
  "The client with this id, or an error."
  [home id]
  (or (first (filter #(= id (:id %)) (all home)))
      (fail "No client with id " (pr-str id) ". See: kiwi client list")))

(defn add!
  "Check and save a new client."
  [home {:keys [id] :as client}]
  (when-not (re-matches #"[a-z0-9-]+" (str id))
    (fail "A client id is lowercase letters, digits and hyphens, got: " (pr-str id)))
  (let [existing (all home)]
    (when (some #(= id (:id %)) existing)
      (fail "There is already a client with id " id "."))
    (checks/required! client "A client")
    (when (:currency client) (checks/known-currency! (:currency client)))
    (when (:lang client) (checks/known-lang! (:lang client)))
    (files/write-edn! (str (fs/path home "clients.edn")) (conj existing client))
    client))
