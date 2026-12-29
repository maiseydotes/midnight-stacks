# Development and acceptance checklist

- [x] Read the development brief and inspect all three approved references.
- [x] Build the dark Compose shell, five destinations, adaptive icon, and empty library screens.
- [x] Implement Room work, edition, copy, location, loan, series, wishlist, scan draft, change, and sync tables with migrations.
- [x] Implement manual entry, duplicate review, batch scan draft/commit, Open Library lookup, and on-device barcode and text recognition.
- [x] Add a first-position Amazon ISBN search shortcut and direct Open Library title/cover suggestion with confirmation; keep personal cover overrides.
- [x] Implement bookcase management and QR label PDF, lending and return history, series coverage, wishlist sharing, and basic statistics.
- [x] Implement ZIP backup and restore with image checksums, recovery copy, local JSON and CSV exports.
- [x] Implement eleven-tab Sheets creation, field-level baseline merge/conflict review, Drive snapshots, and scheduled retries.
- [x] Pass debug compilation, unit tests, Android lint, and ten isolated instrumentation tests on an open Razr Ultra 2025.
- [x] Build and install a debug APK; capture empty Home and Library screenshots.
- [x] Complete live Google authorization, spreadsheet creation and initial sync, and monthly Drive backup listing on Chloe's Cloud project.
- [x] Confirm physical barcode reading from Chloe's video; verify Rapid scan now loads the same ISBN's Open Library title, author, and cover on the Razr, with review required before adding.
- [ ] Verify two-way Sheets edits/conflicts and Drive restore in an isolated test account or backup, without changing Chloe's live collection.
- [ ] Run remaining acceptance scenarios, including interrupted Sheet retries, offline enrichment, and fold/process recreation on the physical device.
- [ ] Configure a private durable release keystore, build a signed release APK, and verify its separate install/update path.
