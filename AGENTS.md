# AGENTS.md

## Overview

kiwi makes invoices from the terminal or a local web page. Babashka (Clojure) holds the
data and logic; [Typst](https://typst.app) lays out the PDF. It runs on your own machine
only: nothing is hosted.

What matters, in order: simple, easy to use, and an invoice that looks great.

Do one thing well. A feature gets in only if it helps make a correct invoice faster.

Keep the codebase simple, clean, and concise.

## Status

The command, the web page and English and French invoices work. Read the
[design](docs/superpowers/specs/2026-12-26-kiwi-design.md) before changing behaviour; the
[build plan](docs/superpowers/plans/2026-12-26-kiwi.md) is how it was built.

## Commands

Running kiwi needs only Babashka (`bb`) and Typst on the `PATH`, installed in any way.
`mise.toml` pins the versions we develop with; using mise is optional, and nothing may
require it. Contributors also need clj-kondo and cljfmt for `make lint`.

```sh
make test               # unit, integration and end-to-end tests; one level: LEVEL=unit
make lint               # formatting and static checks; must pass
make sample             # render the sample invoices into out/
make serve              # the local web page
make help               # everything else
```

## Structure

```
bin/kiwi                 # the command people run
src/kiwi/
  cli/                   # the command: main, prompts, one file per area
  web/                   # server, routes, http, handlers/, views/
  service/               # the rules: invoices, clients, settings
  store/                 # reading and writing files
  pdf/                   # the words on the page, and Typst
  lib/                   # small pure helpers: money, currency, lang, payment
resources/               # currency list, web page CSS and JavaScript
scripts/                 # developer tools, such as the sample invoices
templates/               # the invoice styles: classic, fresh, bold
assets/logo.svg          # kiwi's logo: README, favicon, default on invoices
fonts/                   # bundled fonts and their licence
test/{unit,integration,e2e}/   # unit and integration mirror src/
docs/                    # design and plans
```

Code depends downwards only: `cli` and `web` → `service` → `store`, `pdf`, `lib`. They may
use `pdf/view` to format amounts, and `lib` for lists and wording. `lib` uses nothing above it.

In `web/`, a route picks a handler, the handler calls a service, and a view draws the result.
Views only draw: they never read files or call a service.

## Invoices

- Money is `BigDecimal`, never floating point.
- An issued invoice is a snapshot: never edit, renumber or delete one. Voiding marks it
  VOID and re-renders its PDF.
- A failed render saves nothing and uses no number.
- The CLI and web call the same functions and produce the same PDF.
- Rules and validation live in `service/`, never in the CLI or web, so another interface (an
  API for a mobile app, say) can reuse them. The core takes and returns plain data.
- A change to the invoice's look needs the owner's approval: render it and show it.

## Data and security

- Invoices live in `~/.kiwi/` (`KIWI_HOME`), never in this repository. Tests and samples
  use a temporary folder and made-up people.
- Names, addresses, tax IDs, amounts and payment details are personal data: never log them.
- The web server binds to 127.0.0.1 only. Treat every request as untrusted: escape output
  and reject changes that don't come from kiwi's own pages.

## Testing

**Unit, integration and end-to-end tests are a must.** They're there to catch real
mistakes: a large suite doesn't by itself make a solid app.

- **Every test earns its place.** Before writing one, name the mistake in the product that
  would make it fail. If there's none, don't write it. Never add tests to raise a count or
  coverage, or ones that only repeat the code back. Each test validates a real scenario.
- **Assert on behaviour that can fail:** what a person would see. A check that something
  failed also checks why.
- **A flaky test is a bug.** Find the cause and fix it; never retry or skip it. Wait for
  what you need to happen, never for an amount of time.
- Write the failing test first. A bug fix starts with a test that reproduces it.
- A test that can't reach what it needs fails; never skip it silently.

| Level | Where | Covers |
|---|---|---|
| Unit | `test/unit/` | Parsing, totals and rounding, formatting, without processes or files |
| Integration | `test/integration/` | Real Typst and file system: PDFs, storage, numbering, command and web handlers |
| End to end | `test/e2e/` | `bin/kiwi` and `kiwi serve` as separate processes |

## Style

Follow [STYLES.md](STYLES.md).

## Errors

- Fail clearly and predictably; handle expected errors explicitly, never silently.
- A person sees a message saying what to fix, never a stack trace.

## Commit messages

All commits must follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/).

```
<type>[(<scope>)][!]: <subject>
```

- **type:** lowercase, one of `feat`, `fix`, `chore`, `test`, `docs`, `style`, `refactor`,
  `perf`, `ci`, `build`, `revert`
- **scope:** optional, lowercase, e.g. `feat(web):`
- **`!`:** optional, marks a breaking change
- **subject:** imperative mood, no period; the whole line is at most 72 characters

Commit or push only when asked. Git hooks in `.githooks/` check commit messages and branch
names (`make install` turns them on); never bypass them.

## Branches

- `development` is the default branch; `main` is the release branch. `main` is protected
  on GitHub: changes arrive only by pull request, with no force-push or deletion.
- Name other branches `<type>/<slug>`: a commit type and lowercase words joined by hyphens.
- Keep `development` linear, and delete a branch once it's merged.

## Code changes

- Follow existing patterns before introducing new ones.
- Prefer the simplest implementation that is clear and easy to maintain.
- Add abstractions only when repetition or complexity justifies them.
- Keep changes small and focused; avoid unrelated refactoring.
- Update the README when setup or commands change.
