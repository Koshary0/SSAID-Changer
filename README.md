# SSAID Changer

Change the per-app Android ID (`Settings.Secure.ANDROID_ID`) on a rooted
device. Android stores it as the SSAID in `settings_ssaid.xml`, hence the
name. One APK: a root editor that edits that file permanently, plus an
optional LSPosed **Instant Apply** module so changes take effect without a
reboot. Works with Magisk, KernelSU, APatch, and their forks; Instant Apply
works with LSPosed or Vector.

## Features

- App list with search, filters (all / with ID / no ID yet / favorites),
  sorting, and per-profile support (work profiles included)
- Manual or random Android ID (16 lowercase hex characters), with
  collision and shared-signing-key warnings
- Batch randomize for favorites, with preview and undo
- Timestamped backup before every write; in-app backup restore
- Import/export of overrides, CSV export, change history, log export,
  each saved to a location you choose

## Setup

1. Install the APK from Releases and grant root when asked. Editing and
   saving work with root alone.
2. Optional, for Instant Apply: enable the SSAID Changer module in your
   LSPosed framework, add **System Framework** (`system_server`) and
   **SSAID Changer** (`com.ssaid.changer`) to its scope, and reboot once.
   Target apps do not need to be added to the scope.

## Notes

- An app that has never read its Android ID has no entry yet; saving here
  creates one.
- Apps signed with the same key share an ID scope; changing one changes
  the group, and the editor says so first.
- Some apps cache their ID or use other identifiers, so a change may only
  take effect after clearing that app's data, or not at all. Clear-data is
  off by default.
- Backups live in the app's internal storage and are removed on uninstall;
  export a copy of any backup you want to keep.

## Build

Requires JDK 17 and the Android SDK (platform 36, build-tools 36).

```sh
./run-tests.sh
KS_PASS=... ./build.sh
```

`build.sh` signs with `ssaid-changer.keystore` if present, otherwise a
throwaway key for local builds. CI runs the unit tests, builds, and runs
an emulator smoke test; tag builds publish a release with the APK and its
SHA-256.

