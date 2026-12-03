# Barcode Intake

**Turn an Android phone into an offline stock-counting tool.** Scan a barcode, enter a quantity, and export your count to CSV. Use it for shelf checks, event inventory, or a small stockroom without creating an account.

## Count a shelf

1. Tap **Scan** and aim at one barcode, or choose **Enter code** without a camera.
2. Enter a quantity and, optionally, an item name. Scanning the same exact code again adds to its existing count rather than creating another row.
3. Tap a row to adjust the count, or search by item name or barcode.
4. Tap **Export CSV** and choose where to save it. See [example output](examples/inventory.csv).

## Build

Open this directory in Android Studio with JDK 17 and Android SDK Platform 35. Use Gradle 8.9 and run the app on an Android 6.0+ device. From a shell with the same prerequisites, run `gradle :app:assembleDebug`. The first build needs internet access to resolve dependencies.

Run `bash scripts/test-core.sh` with JDK 17+ to check quantity validation, barcode normalization, search, and CSV escaping without the Android SDK.

## Offline operation and data

- The scanner model is bundled. Barcode images are analyzed on-device, and inventory rows are stored in SQLite. There is no account, backend, or app-declared internet permission. Your chosen CSV destination may sync externally.
- Import the barcode column as text in a spreadsheet to keep leading zeroes. Text beginning with spreadsheet formula characters is escaped on export.
- A rear camera is used for scanning. Manual entry works without a camera. This is one local inventory list, not a shared stock ledger or product catalog.

## License

MIT. See [LICENSE](LICENSE).
