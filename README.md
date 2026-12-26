<p align="center">
  <img src="assets/logo.svg" alt="kiwi logo" width="110">
</p>

<h1 align="center">🥝 kiwi</h1>

<p align="center">Good-looking invoices, quickly, from your terminal or a local web page.</p>

> 🚧 **Work in progress.** The three invoice styles render today. The `kiwi` command and the
> web page are not built yet.

## 🎨 Styles

| `classic` | `fresh` (default) | `bold` |
|:---:|:---:|:---:|
| <img src="docs/images/classic.png" alt="Black and white sample invoice" width="260"> | <img src="docs/images/fresh.png" alt="Green sample invoice" width="260"> | <img src="docs/images/bold.png" alt="Sample invoice with a dark header" width="260"> |

The people and numbers in the samples are made up.

## 🚀 Try it

You need two tools: [Babashka](https://babashka.org) and [Typst](https://typst.app).
With [Homebrew](https://brew.sh):

```sh
brew install borkdude/brew/babashka typst
```

Any other way of installing them works too. If you use [mise](https://mise.jdx.dev), `mise install`
gets the versions kiwi is developed with.

```sh
git clone https://github.com/clovisphere/kiwi.git
cd kiwi
make install   # checks the tools are there and turns on the Git hooks
make sample    # renders the samples into out/
```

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

## 🗺️ Coming next

- ⌨️ `kiwi new`: guided or one-line invoices, with `copy` and `void`
- 🧠 Remembers what you billed a client recently
- 💱 Pick your currency from a list, suggested from your country
- 🖼️ Your own logo, or kiwi's
- 🌐 A local web page, on your machine only, with a live preview and editing

Ideas for later are in [TODO.md](TODO.md), and the [design](docs/superpowers/specs/2026-12-26-kiwi-design.md)
explains the choices.

## 🛠️ Contributing

Run `make` to see every command. `make test` runs the tests and `make lint` checks the code
(it also needs [clj-kondo](https://github.com/clj-kondo/clj-kondo)). See [AGENTS.md](AGENTS.md)
and [STYLES.md](STYLES.md).

## 🔤 Credits

Invoices are set in [Inter](https://rsms.me/inter/), under the [SIL Open Font License](fonts/OFL.txt).

## 📄 License

[MIT](LICENSE). Use it however you like.
