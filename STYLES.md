# Style

kiwi's code should be simple, clean, and idiomatic Clojure. `make lint` (cljfmt and
clj-kondo) enforces the mechanical rules; this file covers the judgement calls.

The author is learning Clojure with this project: write code a newcomer can follow.

## Clojure

- Prefer plain, readable code over clever code. Don't write a macro when a function will do.
- Keep functions small and focused. Thread a value through steps with `->` or `->>`; don't
  thread a single call.
- Prefer `when`, `if-let` and `cond` over nested `if`.
- Keep logic in pure functions; do file, process and network work at the edges.
- Use plain maps and keywords for data; no records or protocols until something needs them.
- Give every namespace and public function a docstring; use `defn-` for the rest.
- Comment only to explain *why*, never *what*.
- Name predicates with a trailing `?` and side-effecting functions with a trailing `!`.
- Keep dependencies to a minimum: use what Babashka includes.

Prefer:

```clojure
(defn payable?
  "Whether the invoice has anything left to pay."
  [{:keys [total]}]
  (and (some? total) (pos? total)))
```

over clever or deeply nested alternatives.

## Errors

- Throw `ex-info` with a message a person can act on; catch it at the CLI and web edges.
- Validate external input at the edge, before it reaches the logic.

## Web

- Keep handlers thin: validate the request, call the logic, render the reply.
- Render HTML on the server with Hiccup. Add JavaScript only when HTML and CSS can't do
  the job.
- Escape all dynamic values.

## Typst

- All text comes from data as strings, never evaluated as markup.
- Name colours, sizes and spacing once, at the top of the template.

## Emojis

Make it fun. Use emojis in `make` output, CLI messages, the README and the local web page.
Start a message with one that says what happened (✅ done, ❌ failed, 🧾 invoice). Keep them
off the invoice itself.

## Makefile

- `make` alone shows the help: an ASCII-art `kiwi` banner 🥝, a one-line tagline, then
  every command.
- Give every command a `## name: emoji description` line; `make help` is built from these.
- Group commands under emoji section headers (🧭 General, 🛠️ Setup, 🧾 Invoices,
  🧪 Testing, 🧹 Cleanup).
- Recipes say what they're doing and when they're done.
- Keep recipes short. If one needs logic, move it into Clojure.
- Add a command only when it works.

## Tests

The testing rules are in [AGENTS.md](AGENTS.md#testing).

- Use `clojure.test`; test behaviour, not implementation.
- Keep tests small and setup minimal.
- Avoid mocks unless there's no simpler option.
- Name test files `*_test.clj`, mirroring `src/`.
