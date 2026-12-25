# Vinodon

A Vine-style video camera for Mastodon: hold the big red button to record, let go to pause, record as many snippets as you like. Vinodon stitches them into one square video that you can post to your Mastodon account.

**Download:** get the APK from the [latest release](https://github.com/KolyaKorruptis/Vinodon/releases/latest).

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="19%" alt="Recording">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="19%" alt="The VHS Glitch filter">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="19%" alt="The Fish Eye filter">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="19%" alt="The filter menu">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="19%" alt="The finished video">
</p>

## Features

- Opens straight into recording. Undo removes the last snippet, Finish puts the video together.
- Uses the phone's full camera: all lenses, pinch to zoom, stabilization where supported.
- Square videos, so portrait and landscape snippets mix freely.
- Videos of up to 7 seconds by default, adjustable from 1 second to 7 minutes.
- Unfinished recordings survive closing the app.
- Posts to Mastodon with caption, alt text, visibility and content warning; with normalised sound, or muted (plays as a loop).
- Camera filters, shown live and chosen per snippet.
- Light and dark theme.
- No Google Play Services, no tracking.

Needs Android 8.0 or newer.

## Building

Requires JDK 17 and the Android SDK (platform 36).

```sh
./gradlew assembleDebug
```

## License

Copyright 2026 KolyaKorruptis

Vinodon is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

It is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for the full text.

SPDX-License-Identifier: GPL-3.0-or-later
