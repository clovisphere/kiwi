<p align="center">
  <img src="assets/logo.svg" alt="kiwi logo" width="110">
</p>

<h1 align="center">🥝 kiwi</h1>

<p align="center">Good-looking invoices, quickly, from your terminal or a local web page.</p>

<p align="center"><a href="HOWTO.md">How to…</a> · <a href="#-install">Install</a> · <a href="#-your-first-invoice">First invoice</a></p>

<p align="center">
  <img src="docs/images/web.png" alt="The kiwi web page: an invoice form with the PDF previewed beside it" width="820">
</p>

## ✨ What it does

- ⚡ One line, a few questions, or one web form, then a numbered PDF
- 🎨 Three styles, with your logo or kiwi's
- 💱 Any currency, suggested from your country
- 🇫🇷 Invoices in English or French
- 🧠 Remembers what you billed each client
- 💳 Tidy payment boxes, with ready-made M-Pesa ones in Kenya
- 🔒 Runs on your machine only: your data stays in a folder you own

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
mkdir -p ~/.local/bin
ln -s "$PWD/bin/kiwi" ~/.local/bin/kiwi       # or any other folder on your PATH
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

## ⌨️ Commands

| Command | What it does |
|---|---|
| `kiwi new` | make an invoice |
| `kiwi list` | every invoice, newest last |
| `kiwi open ACME-261226-001` | open the PDF |
| `kiwi copy ACME-261226-001` | bill the same again, with a new number |
| `kiwi void ACME-261226-001` | keep the number, stamp the PDF VOID |
| `kiwi client add acme`, `kiwi client list` | your clients |
| `kiwi logo ~/logo.png` | your own logo; `--remove` for kiwi's |
| `kiwi serve` | the web page, at http://127.0.0.1:8080 |
| `kiwi help` | every flag |

The [how-to guide](HOWTO.md) covers fixing mistakes, payment details, numbering, backups and
more.

## 🇫🇷 French invoices

Give a client `fr`, or add `--lang fr` to one invoice.

<img src="docs/images/french.png" alt="Sample invoice in French" width="260">

## 📁 Your data

Everything lives in `~/.kiwi/`: plain text files and the PDFs. Back up that folder.

Ideas for later are in [TODO.md](TODO.md), and the
[design](docs/superpowers/specs/2026-12-26-kiwi-design.md) explains the choices.

## 🛠️ Contributing

Run `make` to see every command, and `make install` once to turn on the Git hooks. `make test`
runs the tests and `make lint` checks the code
(it also needs [clj-kondo](https://github.com/clj-kondo/clj-kondo)). See [AGENTS.md](AGENTS.md)
and [STYLES.md](STYLES.md). Developer tools live in [scripts/](scripts/README.md).

## 🔤 Credits

Invoices are set in [Inter](https://rsms.me/inter/), under the [SIL Open Font License](fonts/OFL.txt).

## 📄 License

[MIT](LICENSE). Use it however you like.
