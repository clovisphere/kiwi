# kiwi: design

## Intent
Make an invoice in seconds, without retyping your details and your client's in a web
form. A personal tool, started locally as a CLI or a local web server.

**Priorities:** simplicity, ease of use, and an invoice that looks great.

## Goals
- One command (or one short form) produces a finished PDF invoice.
- Business details, payment info and clients are entered once.
- CLI and web work on the same data and produce the same PDF.
- A chance to learn Clojure.

**The test for any feature:** does it help make a correct invoice faster?

## Non-goals
Hosting, logins, multiple users, emailing, payment tracking, accounting exports,
recurring invoices, currency conversion, editing or deleting issued invoices (void instead).

## Anti-goals
- An invoice that looks like a generic template dump.
- Needing to read docs to make the second invoice.
- A build step, database or front-end framework.

## Approaches considered
| | Trade-off |
|---|---|
| **A. Babashka + Typst (chosen)** | Fast startup, precise layout, web preview is the real PDF. Two installs, template in Typst syntax. |
| B. Babashka + headless Brave | Familiar HTML/CSS, but depends on a browser and print layout is fiddly. |
| C. JVM Clojure + Java PDF library | Most Clojure and Java access, but slow CLI startup. |

A was picked because it best fits simplicity, ease of use and the look.

## Commands
```
kiwi init                          # prompts for your business details
kiwi client add acme               # prompts for client details
kiwi client list
kiwi new                           # guided: client, currency, items, then the optional extras
kiwi new acme --item "Consulting, 12h @ 80" [--item "..."] [--tax 16] [--discount 10] [--currency USD] [--due 30] [--note "..."] [--po PO-77] [--payment "..."] [--date 2026-12-20] [--style fresh]
kiwi list                          # number, date, client, total, VOID if voided
kiwi copy ACME-261226-001             # same client and items, today's date, new number
kiwi void ACME-261226-001             # keeps the number, stamps the PDF VOID
kiwi open ACME-261226-001             # open the PDF
kiwi logo ~/me/logo.png           # use your own logo (--remove goes back to kiwi's)
kiwi serve [--port 8080]
```

- Item syntax: `description, QTY[h] @ PRICE`. The split is at the last comma, so
  descriptions may contain commas. A bad item prints the expected format and creates nothing.
- `new` prints the number, total and PDF path.

## Web
`kiwi serve` listens on 127.0.0.1 only. Server-rendered pages:
- Invoice list, with a link to each PDF, and edit, copy and void buttons.
- One invoice form for new, copy and edit: client picker, item rows, discount, tax, currency, due
  days, note. The real PDF is previewed beside it and refreshes after a pause in typing;
  previewing does not use up an invoice number. The preview never has to be used to create.
- Edit opens the form pre-filled. Creating the corrected invoice gives it the next number and
  voids the old one. Leaving the form, or a failure, changes nothing. A voided invoice cannot be
  edited (copy it instead). Edit is web only; in the CLI, use `void` then `copy`.
- Clients: list and add.
- Logo: upload your own, or remove it.

Because any website open in the browser can send requests to a local server, requests
that change data must be rejected unless they come from kiwi's own pages.

## Logo
- kiwi's own logo (`assets/logo.svg`) appears in the README, as the web favicon, and on
  invoices when you have not added your own.
- Your logo: PNG, JPG or SVG, up to 2 MB, added from the CLI or the web page. kiwi keeps
  its own copy, so moving the original breaks nothing, and each invoice keeps the logo it
  was issued with.

## Currency
- Picked from a list, never typed freely: a dropdown on the web, a searchable numbered list
  in `kiwi init` and `kiwi client add`. `--currency` accepts only codes on the list.
- The default is suggested from the country you set kiwi up in, detected offline: the Mac's
  time zone, else its region setting, else you pick. `init` shows the suggestion to accept or
  change, then saves it, so travelling changes nothing.
- The list is ISO 4217 codes with names, each with its number of decimals (UGX 0, KES 2,
  KWD 3). Amounts are rounded and shown to that many decimals.

## Creating an invoice
- One currency per invoice, chosen before any item; every item uses it.
- Guided `kiwi new`: client, currency (client's default pre-selected), items until a blank
  line, then discount, tax, due days, PO number, date and note. Enter skips each extra.
- PO number is left off the invoice when empty. The date defaults to today; the due date and
  the date in the number follow the invoice date.
- One block of payment details (mode of payment), saved once and printed on every invoice.
  It can be changed for a single invoice (`--payment`, a pre-filled web field, or in guided
  `new`, where Enter keeps it). The saved one is not affected.
- In Kenya (detected as for currency), `init` and the web settings offer M-Pesa Paybill,
  Till (Buy Goods), Send Money and bank transfer, one or more, and build the payment text
  from the numbers you enter. It stays ordinary editable text. kiwi does not connect to M-Pesa.
- Each method of payment prints in its own container with labels and values aligned. In the
  text, a blank line separates methods, a first line without a colon is the title
  ("M-PESA"), and `Label: value` lines become aligned rows.
- Notes: optional free text per invoice, several lines, pre-filled from your default note.
  Payment and Notes are left off the page when empty.

## From and To
Every invoice prints **From** (you) and **To** (the client), each with name and address;
email and tax ID when set. Name and address are required in `init`, `client add` and the web
forms. Addresses can have several lines.

## Memory
From the client's last 2 invoices that are not void (no separate storage):
- Their items (description, unit, price) are offered: by number in guided `new`, as
  one-click buttons on the web. You enter the quantity and may change the price.
- The currency of the most recent one is pre-selected, ahead of the client's default. An
  item remembered in another currency is offered without its price.
- Tax and discount stay 0; the last values are only shown as a hint.

## Styles
Three looks, sharing the same content and layout rules:
- **classic:** black and white, prints well.
- **fresh** (default): kiwi green accent.
- **bold:** a full-color header band.

Pick a default in `kiwi init`, override per invoice (`--style`, or a dropdown on the web).
An invoice keeps the style it was issued with.

## Tax and discount
- Both optional, both 0 unless you add them; a line at 0 is left off the invoice.
- Each is one percentage (0 to 100) for the whole invoice. The discount comes off the
  subtotal first, then tax is added to what is left.

## Room to grow
- A core (money, invoices, storage, PDF) takes and returns plain data, does all validation,
  and knows nothing about the terminal or HTTP. CLI and web are thin layers over it, so an
  API can be added as a third without changing the core.
- No API is built now.

## Data
Stored in `~/.kiwi/` (override with `KIWI_HOME`), as hand-editable EDN:
```
logos/                # copies of your logos
config.edn            # name, address, email, tax ID, payment details, logo,
                      # default currency, due days, note
clients.edn           # id, name, address, email, tax ID
invoices/ACME-261226-001.edn   # full snapshot: sender, client, items, totals
invoices/ACME-261226-001.pdf
```
- An invoice snapshots sender and client, so later edits do not change old invoices.
- Numbers are `<CLIENT ID>-<yymmdd>-<3 digits>`, counted per client and restarting each
  month. `config.edn` can raise the next count, to continue from your current generator. An existing invoice is
  never overwritten.
- For one invoice you can type your own number (safe as a file name, never one already taken)
  or leave it off the PDF; a hidden number is still the file's name.
- Money uses exact decimals, never floating point. Line totals and tax are rounded
  half-up to the currency's decimals.

## The invoice look
- A4, one page for typical invoices, with a repeated table header if it runs longer.
- Clear hierarchy: your name or logo, invoice number and dates, billed-to, items,
  the total again under the items, then payment details and note. A large total due,
  with its due date, sits at the top of the first page in every style.
- Restrained: at most one accent color, generous white space, right-aligned figures,
  a bundled open-licence font so it looks the same everywhere.
- Tax and discount lines disappear cleanly when not set; without your own logo, kiwi's is used.

**Sign-off:** the first thing built is a sample PDF of each style with made-up data. You
approve the looks, with as many rounds as needed, before the CLI and web are built around it.

## Constraints
- Anyone can run it with little setup: only Babashka and Typst on the `PATH`, installed any way
  (Homebrew, mise, a download). Fonts are bundled. `mise.toml` is optional.
- A missing tool gives a message saying how to install it.
- Runs on macOS.

## Testing
Automated tests for item parsing, totals and rounding, numbering, and web request
handling. The look is checked by eye.

## Defaults I chose (change any)
- A4 paper, English only, due in 14 days.

## Left to the builder
File and namespace layout, HTTP and HTML libraries, exact typography and accent color
(subject to sign-off).

## Languages

Invoices print in English or French (`en`, `fr`). The language is the invoice's `--lang`, else
the client's, else yours. French uses its own words, dates and figures (`1 234,50 USD`). Only
the invoice is translated: the command and the web page stay in English. Text you type (items,
notes, payment details) is printed as typed.
