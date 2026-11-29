#!/usr/bin/env bash
set -euo pipefail
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
pattern=$(sed -n "s/.*sed -nE '\([^']*\)'.*/\1/p" "$root/.github/workflows/android.yml")
test -n "$pattern"
expected=9ae58f55472bf76f31df5f11450e5c169696a0fdb49f4ee7e9bcdfc922c20d02
other=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
parse() { printf '%s\n' "$@" | sed -nE "$pattern" | sort -u; }
for prefix in 'Signer #1' 'V2 Signer:' 'V3 Signer:' 'V3.1 Signer:' 'V3.2 Signer:'; do
    test "$(parse "$prefix certificate SHA-256 digest: $expected")" = "$expected"
done
test "$(parse "V2 Signer: certificate SHA-256 digest: $expected" "V3 Signer: certificate SHA-256 digest: $expected")" = "$expected"
test "$(parse 'Number of signers: 1')" != "$expected"
test "$(parse 'V2 Signer: certificate SHA-256 digest: invalid')" != "$expected"
test "$(parse "V2 Signer: certificate SHA-256 digest: $other")" != "$expected"
test "$(parse "Signer #1 certificate SHA-256 digest: $expected" "Signer #2 certificate SHA-256 digest: $other")" != "$expected"
printf 'Release signature parser checks passed.\n'
