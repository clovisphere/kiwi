<p align="center">
  <img src="assets/logo.svg" alt="kiwi logo" width="110">
</p>

<h1 align="center">🥝 kiwi</h1>

<p align="center">Good-looking invoices, quickly, from your terminal or a local web page.</p>

## 🎨 Styles

| `classic` | `fresh` (default) | `bold` |
|:---:|:---:|:---:|
| <img src="docs/images/classic.png" alt="Black and white sample invoice" width="260"> | <img src="docs/images/fresh.png" alt="Green sample invoice" width="260"> | <img src="docs/images/bold.png" alt="Sample invoice with a dark header" width="260"> |

The people and numbers in the samples are made up.

## 🚀 Install

You need two tools on your `PATH`: [Babashka](https://babashka.org) and
[Typst](https://typst.app). Install them however you like:

| You use | Typst | Babashka |
|---|---|---|
| [mise](https://mise.jdx.dev) | `mise install` in the kiwi folder gets both | |
| [MacPorts](https://www.macports.org) | `sudo port install typst` | not in MacPorts: use [its installer](https://github.com/babashka/babashka#installation) |
| [Homebrew](https://brew.sh) | `brew install typst` | `brew install borkdude/brew/babashka` |

mise gets the versions kiwi is developed with. To have them on your `PATH` in every folder,
[activate mise](https://mise.jdx.dev/getting-started.html) and add them with `mise use -g`.

```sh
git clone https://github.com/clovisphere/kiwi.git
cd kiwi
make install                                  # checks the two tools are there
ln -s "$PWD/bin/kiwi" ~/.local/bin/kiwi       # any folder on your PATH will do
```

## 🧾 Your first invoice

```sh
kiwi init                # your details, currency and how you get paid
kiwi client add acme     # who you bill
kiwi new                 # answers a few questions, then writes the PDF
```

Enter skips anything optional. Discount and tax are 0 unless you say otherwise. In Kenya,
`kiwi init` offers ready-made M-Pesa blocks.

Or in one line:

```sh
kiwi new acme --item "Consulting, 12h @ 80" --item "Hosting, 1 @ 40" --tax 16
```

An item is `description, quantity @ price`; add `h` to the quantity for hours. Write figures
without thousands separators (`8000`, not `8,000`). Other flags: `--discount`, `--currency`,
`--due` (days), `--date`, `--po`, `--note`, `--payment`, `--style`, `--lang`.

## ⌨️ Commands

| Command | What it does |
|---|---|
| `kiwi list` | every invoice, newest last |
| `kiwi open INV-2026-001` | opens the PDF |
| `kiwi copy INV-2026-001` | same client and items, today's date, new number |
| `kiwi void INV-2026-001` | keeps the number and stamps the PDF VOID |
| `kiwi client list` | your clients |
| `kiwi logo ~/logo.png` | your own logo (PNG, JPG or SVG); `--remove` for kiwi's |
| `kiwi serve` | the web page, on this computer only |
| `kiwi help` | everything |

An issued invoice is never edited or deleted. To correct one from the command line, void it
and make a new one.

## 🌐 In the browser

```sh
kiwi serve               # then open http://127.0.0.1:8080
```

One form with the PDF previewed beside it as you type. **Edit** on an invoice opens the same
form filled in; saving issues a new number and voids the old one.

## 🇫🇷 French invoices

Invoices print in English or French. Set yours in `kiwi init`, one per client in
`kiwi client add`, or one invoice with `--lang fr`. The command and the web page stay in
English, and what you type is printed as typed.

<img src="docs/images/french.png" alt="Sample invoice in French" width="260">

## 💳 How payment details are laid out

Each method of payment gets its own block. Write a title, then `Label: value` lines, and leave
a blank line between methods:

```
M-PESA
Paybill: 000000
Account: INV-2026-014

Bank transfer
Bank: Example Bank
Account no.: 0000000000
```

## 📁 Your data

Everything lives in `~/.kiwi/` (set `KIWI_HOME` to move it): plain text files plus the PDFs.
Back up that folder. Already numbering invoices elsewhere? `kiwi init` and the settings page show the next number;
raise it to carry on from there.

Ideas for later are in [TODO.md](TODO.md), and the [design](docs/superpowers/specs/2026-12-26-kiwi-design.md)
explains the choices.

## 🛠️ Contributing

Run `make` to see every command, and `make install` once to turn on the Git hooks. `make test`
runs the tests and `make lint` checks the code
(it also needs [clj-kondo](https://github.com/clj-kondo/clj-kondo)). See [AGENTS.md](AGENTS.md)
and [STYLES.md](STYLES.md). Developer tools live in [scripts/](scripts/README.md).

## 🔤 Credits

Invoices are set in [Inter](https://rsms.me/inter/), under the [SIL Open Font License](fonts/OFL.txt).

## 📄 License

[MIT](LICENSE). Use it however you like.
