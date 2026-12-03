#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
trap 'rm -f "$tmp/InventoryChecks.java"; rmdir "$tmp"' EXIT
{ cat scripts/InventoryChecks.java; sed '/^package /d; /^import java.util.Locale;/d; s/Locale.ROOT/java.util.Locale.ROOT/g' app/src/main/java/io/github/flexest/barcodeintake/Inventory.java; } > "$tmp/InventoryChecks.java"
java "$tmp/InventoryChecks.java"
