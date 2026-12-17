<p align="center">
  <img src="assets/pipibox-icon.svg" width="88" alt="PipiBox app icon">
</p>
<h1 align="center">PipiBox</h1>
<p align="center">
  <strong>Follow the creators you support and keep track of what you read.</strong><br>
  An unofficial Android client for reading and organizing pixivFANBOX posts.
</p>
<p align="center"><a href="README.md">日本語</a> · English</p>
<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin and Compose">
  <img src="https://img.shields.io/badge/Library-On--device-FF9F0A" alt="On-device library">
  <img src="https://img.shields.io/badge/License-Apache--2.0-202124" alt="Apache License 2.0">
</p>
<p align="center">
  <a href="https://github.com/inaho-tech/PipiBox/releases"><img src="https://img.shields.io/badge/Get_it_on-GitHub_Releases-24292f?style=for-the-badge&amp;logo=github" alt="Get it on GitHub Releases"></a>
</p>

## Screenshots

These screenshots show sample data in dark mode.

<table>
  <tr>
    <td align="center"><img src="screen-shot/home-tab.png" width="240" alt="PipiBox – Home"><br><sub>Home</sub></td>
    <td align="center"><img src="screen-shot/search-tab.png" width="240" alt="PipiBox – Search"><br><sub>Search</sub></td>
    <td align="center"><img src="screen-shot/creator-tab.png" width="240" alt="PipiBox – Creators"><br><sub>Creators</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="screen-shot/creator-page.png" width="240" alt="PipiBox – Creator profile"><br><sub>Creator profile</sub></td>
    <td align="center"><img src="screen-shot/post.png" width="240" alt="PipiBox – Post details"><br><sub>Post details</sub></td>
    <td align="center"><img src="screen-shot/library-tab.png" width="240" alt="PipiBox – Library"><br><sub>Library</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="screen-shot/mypage-tab.png" width="240" alt="PipiBox – My page"><br><sub>My page</sub></td>
  </tr>
</table>

## About PipiBox

PipiBox brings creator discovery, post reading, and an on-device library together in one Android app. Guests can read public posts. Sign in through the official pixivFANBOX login page to read posts available to your account and use account features.

## Privacy by design

- The reading library and browsing history stay on the device and are separated by account.
- pixivFANBOX handles sign-in. Stored session information is encrypted with a key managed by Android Keystore.
- A six-digit PIN can lock PipiBox at startup or when you return to the app.

PipiBox connects to pixivFANBOX, the media and embedded services shown in posts, and GitHub Releases for app updates. Update checks do not send FANBOX credentials to GitHub.

## Features

### Home and discovery

- After signing in, swipe between the latest feed and posts from creators you support.
- Browse supported, followed, recently viewed, and muted creators. Guests can find public posts from Home.
- Search by creator name or ID, or open a FANBOX URL.

### Reading and in-app browser

- Read posts, search their text, follow preview cards, and view images full screen.
- Open FANBOX support plans, newsletters, and help in the app.

### Library and exports

- Save posts to Read Later or collections, and resume interrupted reading.
- Export eligible posts as a PDF or save their images as a PDF or ZIP.

### Settings and interaction

- Choose a theme, wallpaper colors, or one of five accent colors.
- Hide Android's status and navigation bars with Focus mode. Swipe from a screen edge to reveal them temporarily.
- Check and download updates from GitHub Releases.

## Project structure

~~~text
.
├── app/          Android app (Kotlin / Jetpack Compose)
├── assets/       README assets
├── screen-shot/  App screenshots
├── fanbox-api/   FANBOX requests and response parsing
└── gradle/       Gradle configuration and wrapper
~~~

## Build

Requirements:

- Android Studio compatible with AGP 9.5.3
- JDK 21
- Android SDK 37.2

~~~powershell
.\gradlew.bat :fanbox-api:test :app:testDebugUnitTest :app:assembleRelease
~~~

Use `./gradlew` on macOS or Linux. The unsigned APK is generated at `app/build/outputs/apk/release/app-release-unsigned.apk`.

## Updates

PipiBox checks [GitHub Releases](https://github.com/inaho-tech/PipiBox/releases) at startup and shows release notes when an update is available. Choose **Update** to download the APK. PipiBox verifies the application ID, version, signing certificate, and any published SHA-256 digest before opening Android's installer. Android asks for permission the first time PipiBox requests an installation.

If you choose **Later**, you can update from **My page → Settings → Update**. Mock mode skips update checks.

For a fresh install, choose `PipiBox-X.Y.Z.apk`. Starting with v0.3.37, the updater uses the repository ID and accepts release URLs under either name. If an older version cannot find updates, download the APK from the link above and install it over the existing app.

For a new release, advance the version name and code, create a `vX.Y.Z` GitHub release, and attach `PipiBox-X.Y.Z.apk` signed with the same key as the installed app.

## Responsible use

Save only content you have permission to keep, and follow the terms and rules of the services you use.

## License

[Apache License 2.0](LICENSE). Required notices and license texts are in [NOTICE](NOTICE), [the license assets](app/src/main/assets/licenses/), and the app's license screen.

## Author

[Inaho Tech](https://github.com/inaho-tech)
