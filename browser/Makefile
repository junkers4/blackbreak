VERSION ?= 0.0.0-dev
.PHONY: build test test-e2e pack
build:
	node build.mjs

# the texts and the target parser
test: build
	node --test test/*.test.mjs

# Chromium with the extension, a local web server standing in for the sites; a real window under
# xvfb-run when there is one (headless Chromium calls every tab visible and focused)
test-e2e: build
	if command -v xvfb-run >/dev/null; then xvfb-run -a node test/e2e.mjs; else node test/e2e.mjs; fi

pack:
	node build.mjs pack $(VERSION)
