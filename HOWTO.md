# 🧭 How to…

Short answers to everyday jobs. New here? [Install kiwi](README.md#-install) first.

- [Set yourself up](#set-yourself-up)
- [Add or fix a client](#add-or-fix-a-client)
- [Make an invoice](#make-an-invoice)
- [Fix a mistake](#fix-a-mistake)
- [Bill the same thing again](#bill-the-same-thing-again)
- [Add payment details](#add-payment-details)
- [Invoice in French](#invoice-in-french)
- [Use your own logo](#use-your-own-logo)
- [Carry on from your old numbering](#carry-on-from-your-old-numbering)
- [Back up or move your data](#back-up-or-move-your-data)
- [Sort out a problem](#sort-out-a-problem)

## Set yourself up

```sh
kiwi init
```

It asks for your name, address, currency, invoice language, how you get paid, a note, the days
until payment is due, a style and where the invoice count starts. Run it again to change something:
Enter keeps what is in `[brackets]`.

## Add or fix a client

```sh
kiwi client add acme     # a short id: lowercase letters, digits and hyphens
kiwi client list
```

A client can have their own currency and invoice language.

To change or remove one, edit `~/.kiwi/clients.edn` in any text editor. Keep the brackets and
quotes as they are:

```clojure
[{:id "acme",
  :name "Acme Logistics Ltd",
  :address "2 Demo Street\nNairobi",
  :email "",
  :tax-id "",
  :currency nil,
  :lang nil}]
```

Invoices already issued keep the details they were made with.

## Make an invoice

Answer questions:

```sh
kiwi new
```

Or say it all at once:

```sh
kiwi new acme --item "Consulting, 12h @ 80" --item "Hosting, 1 @ 40" --tax 16
```

| Flag | For |
|---|---|
| `--item "what, qty @ price"` | one line; repeat it for more. `12h` means 12 hours |
| `--tax 16`, `--discount 10` | percentages; both are 0 unless given |
| `--currency USD` | a currency other than the usual one |
| `--due 30` | days until payment is due |
| `--date 2026-12-20` | a date other than today |
| `--po PO-77` | the client's purchase order number |
| `--number A-7` | your own invoice number instead of the usual one |
| `--no-number` | leave the number off the PDF (kiwi still lists it) |
| `--note "..."`, `--payment "..."` | replace your usual text; `""` leaves it off |
| `--style bold` | `fresh`, `classic` or `bold` |
| `--lang fr` | `en` or `fr` |

Write figures without thousands separators: `8000`, not `8,000`.

In the browser, run `kiwi serve`, open http://127.0.0.1:8080 and fill in the form. The PDF
previews beside it, and nothing is numbered until you press **Create invoice**.

## Fix a mistake

An issued invoice is never changed or deleted.

- **In the browser:** press **Edit**, correct the form and save. You get a new number, and the
  old invoice is stamped VOID.
- **In the terminal:** `kiwi void ACME-261226-001`, then `kiwi new`.

Send your client the new PDF.

## Bill the same thing again

```sh
kiwi copy ACME-261226-001
```

Same client, items, tax and discount, dated today with a new number. The PO number is left
out, and your usual payment details and due days apply.

`kiwi new` also offers the items you billed that client recently.

## Add payment details

Each method gets its own box on the invoice. Write a title, then `Label: value` lines, with a
blank line between methods:

```
M-PESA
Paybill: 000000
Account: INV

Bank transfer
Bank: Example Bank
Account no.: 0000000000
```

In Kenya, `kiwi init` (the first time) and the web **Settings** page can write M-Pesa Paybill,
Till, Send Money and bank transfer boxes for you.

## Invoice in French

For one client, answer `fr` when you add them. For everyone, choose `fr` in `kiwi init`. For
one invoice:

```sh
kiwi new acme --item "Conseil, 2h @ 80" --lang fr
```

kiwi translates its own words and formats dates and amounts. What you type (items, notes,
payment details) is printed as typed.

## Use your own logo

```sh
kiwi logo ~/Pictures/logo.png     # PNG, JPG or SVG, up to 2 MB
kiwi logo --remove                # back to kiwi's
```

It applies to new invoices; older ones keep the logo they had.

## Change or hide the invoice number

kiwi fills in a number for you. To use your own for one invoice, pass `--number A-7` or type it
in the form's **Invoice number** box: letters, digits, dots, dashes and underscores. A number
that is already taken is refused.

To send an invoice with no number on it, pass `--no-number` or tick **Leave the number off**.
kiwi still numbers it privately, so `kiwi list`, `open` and `void` work as usual. An issued
invoice keeps its number: to change it, void the invoice and make a new one.

## Carry on from your old numbering

Run `kiwi init` (or open **Settings** in the browser) and set **Start the invoice count at**, say
`57`. Your next invoice ends in `057`.

A number names the client, then the date: `ACME-261226-001` is Acme's first invoice of
December 2026, made on the 26th. Each client counts from `001` again every month.
You can skip ahead, but not back to a number already used.

## Back up or move your data

Everything is in `~/.kiwi/`: your settings, clients, logos and every invoice with its PDF.
Copy that folder to back it up. To keep it somewhere else, set `KIWI_HOME`:

```sh
export KIWI_HOME="$HOME/Documents/invoices"
```

## Sort out a problem

| You see | Do this |
|---|---|
| `Babashka is missing` or `Typst is missing` | [install them](README.md#-install) and check they are on your `PATH` |
| `kiwi is not set up yet` | `kiwi init` |
| `Could not read …edn` | fix the file it names; a bracket or quote is usually out of place |
| `Port 8080 is taken` | `kiwi serve --port 8081` |
| `No client with id …` | `kiwi client list` |
