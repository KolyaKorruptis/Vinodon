# Vinodon

A Vine-style video camera for Mastodon: hold the big red button to record, let go to pause, record as many snippets as you like. Vinodon stitches them into one square video that you can post to your Mastodon account.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="19%" alt="Recording">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="19%" alt="The VHS Glitch filter">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="19%" alt="VHS Glitch and Fish Eye together">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="19%" alt="The filter menu with two active filters">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="19%" alt="The finished video with music">
</p>

## Features

- Opens straight into recording. Undo removes the last snippet, Finish puts the video together.
- Uses the phone's full camera: all lenses, pinch to zoom, stabilization where supported.
- Square videos, so portrait and landscape snippets mix freely.
- Videos of up to 7 seconds by default, adjustable from 1 second to 7 minutes.
- Unfinished recordings survive closing the app.
- Muted, with its original sound or with music from your phone, chosen per video for sharing and posting alike; the volume is normalised.
- Posts to Mastodon with caption, alt text, visibility and content warning; muted videos play as a loop.
- Camera filters, shown live and chosen per snippet, up to two at a time.
- Light and dark theme.
- No Google Play Services, no tracking.

Needs Android 8.0 or newer.

## Download

Get the APK from the [latest release](https://github.com/KolyaKorruptis/Vinodon/releases/latest), or let Obtainium keep it up to date. If the button doesn't open Obtainium, add `https://github.com/KolyaKorruptis/Vinodon` in Obtainium by hand.

<div align=center>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%7B%22id%22%3A%22io.github.kolyakorruptis.vinodon%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FKolyaKorruptis%2FVinodon%22%2C%22author%22%3A%22KolyaKorruptis%22%2C%22name%22%3A%22Vinodon%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EVinodon-%5B0-9%5D.%2A%5B.%5Dapk%24%5C%22%2C%5C%22appName%5C%22%3A%5C%22Vinodon%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22KolyaKorruptis%5C%22%2C%5C%22about%5C%22%3A%5C%22Short%20videos%20for%20Mastodon.%5C%22%7D%22%7D"><img src="images/badge_obtainium.png" alt="Get it on Obtainium" width="31%"></a>
</div>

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
