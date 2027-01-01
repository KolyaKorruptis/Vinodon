<div align="center">
  <img src="images/logo.svg" width="120" alt="Vinodon logo: a white brush-stroke V on a red circle">
  <h1>Vinodon</h1>
</div>

<div align="center">

[![Latest version](https://img.shields.io/github/v/release/KolyaKorruptis/Vinodon.svg?label=latest&labelColor=B71C1C&color=E53935&style=for-the-badge)](https://github.com/KolyaKorruptis/Vinodon/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/KolyaKorruptis/Vinodon/total?label=downloads&logo=GitHub&labelColor=B71C1C&color=E53935&style=for-the-badge)](https://github.com/KolyaKorruptis/Vinodon/releases)
[![License](https://img.shields.io/github/license/KolyaKorruptis/Vinodon.svg?labelColor=B71C1C&color=E53935&style=for-the-badge)](LICENSE)

</div>

A Vine-style video app for Mastodon.

Hold the red button to record, let go to pause, record as many snippets as you like. Vinodon stitches them into a video that you can post to your Mastodon account or share with other apps.

## Features

- **Camera**: supports the phone's full camera set, with all lenses, pinch to zoom, and stabilization if available.
- **Filters**: use and mix retro camera filters from the MTV age!
- **Speed**: film in fast forward (2×, 3× or 4×) or in slow motion (if the camera supports it).
- **Stop motion**: tap the button instead of holding it to take a single picture.
- **Snippets**: play back what you have so far and undo what you don't like. Unfinished recordings survive closing the app so you can continue filming whenever you like.
- **Sound**: post or share your video muted (so it loops on Mastodon) or with its original sound. Or add a music file from your phone as a soundtrack!
- **Private**: no ads, no tracking, all processing happens on the phone.

## Screenshots

<div align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="19%" alt="Recording">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="19%" alt="Cut-Up in fast forward">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="19%" alt="Disco Ball and Sunburn together">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="19%" alt="TV Wall and Fish Eye in slow motion">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="19%" alt="The finished video with music">
</div>

## Requirements

Android 8.0 or newer.

## Download

Get the APK from the [latest GitHub release](https://github.com/KolyaKorruptis/Vinodon/releases/latest) or let Obtainium keep it up to date (recommended).

<div align=center>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%7B%22id%22%3A%22io.github.kolyakorruptis.vinodon%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FKolyaKorruptis%2FVinodon%22%2C%22author%22%3A%22KolyaKorruptis%22%2C%22name%22%3A%22Vinodon%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EVinodon-%5B0-9%5D.%2A%5B.%5Dapk%24%5C%22%2C%5C%22appName%5C%22%3A%5C%22Vinodon%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22KolyaKorruptis%5C%22%2C%5C%22about%5C%22%3A%5C%22Short%20videos%20for%20Mastodon.%5C%22%7D%22%7D"><img src="images/badge_obtainium.png" alt="Get it on Obtainium" width="31%"></a>
</div>

## Building

Requires JDK 17 and the Android SDK (platform 36).

```sh
./gradlew assembleDebug
```

The APK ends up in `app/build/outputs/apk/debug/`.

## Credits

The icons in the app are Google's [Material Icons](https://github.com/google/material-design-icons) (Apache 2.0). The lettering in the Vinodon wordmark is set in [Figtree](https://github.com/erikdkennedy/figtree) (SIL Open Font License).

## License

Copyright 2026 KolyaKorruptis

Vinodon is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

It is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for the full text.

SPDX-License-Identifier: GPL-3.0-or-later
