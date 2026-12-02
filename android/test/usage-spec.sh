#!/bin/bash
# The shared usage cases (spec/usage.json) against the Java port (Usage.java), on the host JVM.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
src=$here/../app/src/main/java/io/github/junkers4/blackbreak
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -nowarn -Xlint:-options --release 8 -d "$out" "$src/Json.java" "$src/Usage.java" "$here/java/UsageSpec.java"
java -cp "$out" UsageSpec "$here/../../spec/usage.json"
