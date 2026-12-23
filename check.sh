#!/usr/bin/env bash
# Compiles, runs the tests and prints only what matters.
#   ./check.sh                 everything, required before a commit
#   ./check.sh ExchangeTest    only these test classes, for quick feedback
cd "$(dirname "$0")" || exit 1

task=:shared:jvmTest
args=("$task")
for name in "$@"; do args+=(--tests "*$name"); done
[ $# -eq 0 ] && args+=(:desktopApp:compileKotlin)

results=shared/build/test-results/jvmTest
log=build/check.log
mkdir -p build
rm -rf "$results" # Otherwise old results are mixed in, or nothing runs at all

run=(sh gradlew "${args[@]}" --console=plain)
command -v nix >/dev/null && run=(nix develop -c "${run[@]}")
"${run[@]}" >"$log" 2>&1
code=$?

grep -E '^e: |\] FAILED$|^BUILD|tests completed' "$log" | head -40
grep -hs -A3 '<failure' "$results"/*.xml | cut -c1-400 | head -60
[ $code -eq 0 ] && echo "$(cat "$results"/*.xml | grep -c '<testcase') tests passed"
[ $code -ne 0 ] && echo "Full log: $log"

other=../DnD-Fight-Manager-KMP/composeApp/src/jvmMain/kotlin/de/luca/dnd_exchange/Exchange.kt
if [ -f "$other" ] && ! cmp -s "$other" shared/src/commonMain/kotlin/de/luca/dnd_exchange/Exchange.kt; then
    echo "Exchange.kt differs from the copy in the other app"
    code=1
fi
exit $code
