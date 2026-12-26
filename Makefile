# ==============================================================================
# 🥝  kiwi: developer commands. Run `make` to list them.
# ==============================================================================

.DEFAULT_GOAL := help

# --------------------------
# 🧭 General
# --------------------------

.PHONY: help
## help: 🧭 Show this list.
help:
	@printf '%s\n' '    __   _          _'
	@printf '%s\n' '   / /__(_)      __(_)'
	@printf '%s\n' '  / //_/ / | /| / / /'
	@printf '%s\n' ' / ,< / /| |/ |/ / /'
	@printf '%s\n' '/_/|_/_/ |__/|__/_/'
	@printf '\n🥝 %s\n' 'Good-looking invoices, quickly.'
	@printf '%s\n\n' 'Usage: make <target>'
	@awk '/^## / { line = substr($$0, 4); at = index(line, ": "); \
		printf "  make %-10s %s\n", substr(line, 1, at - 1), substr(line, at + 2) }' $(MAKEFILE_LIST)

# --------------------------
# 🛠️ Setup
# --------------------------

.PHONY: install
## install: 📦 Check the tools kiwi needs and turn on the Git hooks.
install:
	@command -v bb >/dev/null || { echo "❌ Babashka is missing: see https://babashka.org, or run mise install"; exit 1; }
	@command -v typst >/dev/null || { echo "❌ Typst is missing: see https://typst.app, or run mise install"; exit 1; }
	@git config core.hooksPath .githooks
	@echo "✅ Ready, Git hooks on. Try: make sample"

# --------------------------
# 🧾 Invoices
# --------------------------

.PHONY: sample
## sample: 🎨 Render sample invoices in every style into out/.
sample:
	@echo "🎨 Painting samples..."
	@bb -m samples

.PHONY: serve
## serve: 🌐 Open the web page on this computer. PORT=8080 by default.
serve:
	@bin/kiwi serve $(if $(PORT),--port $(PORT))

# --------------------------
# 🧪 Testing
# --------------------------

LEVELS := unit integration e2e

.PHONY: test
## test: 🧪 Run the tests. LEVEL=unit runs one level.
test:
	$(if $(filter-out $(LEVELS),$(LEVEL)),$(error LEVEL must be one of: $(LEVELS)))
	@echo "🧪 Running $(or $(LEVEL),all) tests..."
	@bb test $(LEVEL)

.PHONY: lint
## lint: 🔍 Check formatting and static analysis (FIX=1 reformats).
lint:
	@echo "🔍 Looking closely..."
	@bb format $(if $(FIX),fix)
	@clj-kondo --lint src scripts test
	@echo "✅ Spotless"

# --------------------------
# 🧹 Cleanup
# --------------------------

.PHONY: clean
## clean: 🧹 Remove samples and caches.
clean:
	@rm -rf out .cpcache .clj-kondo/.cache
	@echo "✅ Clean"
