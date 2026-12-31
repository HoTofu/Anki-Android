Unofficial preview build of AnkiDroid with review support for Even Realities G2 glasses.
It is not made or endorsed by the AnkiDroid project.

**Not yet tried on real glasses.** Sync or back up your collection before relying on it.

## Files

- `AnkiDroid-*-universal-debug.apk`: the Android app (Android 7.0 or later). It contains no Even license file.
- `ankidroid-g2.ehpk`: the Even Hub plugin, only needed for Even app plugin mode.
- `SHA256SUMS.txt`: checksums.

## Good to know

- This is a debug build with app ID `com.ichi2.anki.debug`. It installs next to regular AnkiDroid,
  so sync with AnkiWeb to bring your cards over.
- Each build is signed with a new debug key. To update, you may have to uninstall first:
  sync before you do, and import your license file again afterwards.
- Bluetooth mode needs glasses firmware 2.5.0 or later and your own Even Enterprise SDK license.

Setup steps: [even-g2/README.md](https://github.com/HoTofu/Anki-Android/blob/even-g2-reviews/even-g2/README.md)
