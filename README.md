# Vinodon

A Vine-style video camera for Mastodon: hold the big red button to record, let go to pause, record as many snippets as you like. Vinodon stitches them into one square video that you can post to your Mastodon account.

**Status:** early development, not usable yet.

## Goals

- Opens straight into recording.
- Great picture quality without fiddling: the phone's full camera (all lenses, pinch to zoom), stabilization where supported.
- Square videos, so portrait and landscape snippets mix freely.
- Unfinished recordings survive closing the app.
- Post to Mastodon with caption, alt text, visibility and content warning; with normalised sound, or muted (plays as a loop).
- No Google Play Services, no tracking.

## Building

Requires JDK 17 and the Android SDK (platform 36).

```sh
./gradlew assembleDebug
```

## License

GPL-3.0, see [LICENSE](LICENSE).
