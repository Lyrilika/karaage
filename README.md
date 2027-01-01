<p align="center">
  <img src="branding/karaage-icon.png" alt="Karaage icon" width="128" height="128">
</p>

<h1 align="center">Karaage</h1>

<p align="center">
  <a href="../../releases/latest"><img alt="Latest release" src="https://badgen.net/github/release/Lyrilika/karaage/latest?label=release&amp;labelColor=30262e&amp;color=e08a2b"></a>
  <img alt="Platforms" src="https://badgen.net/badge/platform/Android%2013+/594b61?labelColor=30262e">
</p>

<p align="center">
  <b>Animated iOS .tendies wallpapers on Android, no root needed.</b>
</p>

Karaage plays iOS `.tendies` wallpapers as a real Android live wallpaper: browse the community galleries or import your own files, then watch the scene move from your lock screen to your home screen as you unlock.


## Screenshots:

<table width="100%">
  <tr>
    <td width="50%" align="center" valign="top">
      <a href=".github/screenshots/lock-and-home.jpg"><img src=".github/screenshots/lock-and-home.jpg" alt="The Warm Horizon wallpaper by Dan on the lock screen and on the home screen after unlocking" width="100%"></a>
      <br><b>Lock and home screen</b>
    </td>
    <td width="50%" align="center" valign="top">
      <a href=".github/screenshots/gallery.jpg"><img src=".github/screenshots/gallery.jpg" alt="Community gallery with search, next to the download page of a wallpaper" width="100%"></a>
      <br><b>Community gallery</b>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top">
      <a href=".github/screenshots/library.jpg"><img src=".github/screenshots/library.jpg" alt="Library with the frame rate setting, next to the live preview of a wallpaper" width="100%"></a>
      <br><b>Library and live preview</b>
    </td>
    <td width="50%" align="center" valign="top">
      <a href=".github/screenshots/dark-mode.jpg"><img src=".github/screenshots/dark-mode.jpg" alt="Gallery and library in dark mode" width="100%"></a>
      <br><b>Dark mode</b>
    </td>
  </tr>
</table>

## Features

- **Live wallpaper** — Plays the layers, springs, particles and looping animations inside a `.tendies` file, with separate lock, unlock and sleep scenes and tilt parallax.
- **Gallery** — Scroll, search and sort wallpapers from the CAPlayground and Nugget collections, then download them in the app.
- **Library** — Import your own `.tendies` files, preview each scene before applying it, and switch between your wallpapers.
- **30, 60, 90 or 120 Hz** — Pick the frame rate that suits your screen and battery.
- **Easy on the battery** — Drops to 30 Hz while Battery Saver is on, skips the parts of a layer you cannot see, and draws nothing while the wallpaper is hidden or standing still.
- **System colors** — Android can theme itself with the colors of your wallpaper.
- **Private and careful** — No root, ads or tracking. Internet access is the only permission, and the gallery stays offline until you connect it. Imported files are checked, and scripts inside them are never run.

## Notices

- Karaage is a community-made project. It is **not affiliated with, endorsed by, or sponsored by Apple or Google**.
- Wallpapers and their artwork belong to their respective owners. Karaage does **not** bundle any of them.
- The galleries are external services hosted on GitHub. Their availability and content are controlled by their maintainers.
- Some iOS effects have no Android counterpart yet. The preview tells you when a wallpaper uses one.
- AI disclosure: Karaage was developed with AI assistance. AI tools wrote and revised parts of the code.

## Installation

### Download (Recommended)

Download `Karaage.apk` from the [latest release](../../releases/latest) and open it on a phone with Android 13 or newer.

### Build from source

You need JDK 17 and the Android SDK with `platforms;android-37.2` and `build-tools;37.0.0`.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

The APK ends up in `app/build/outputs/apk/release`. It is signed with your local debug key unless you set these variables:

| Variable | Value |
|---|---|
| `KEYSTORE_FILE` | Path to your keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key name |
| `KEY_PASSWORD` | Key password |

## License and third-party notices

Karaage's original code is licensed under the **[GNU Affero General Public
License, version 3](LICENSE) (AGPL-3.0)**.
Third-party code, libraries and artwork retain their own copyrights and licenses.

## Acknowledgements

Karaage builds on the work of open-source projects and services, such as:

- [Glasmio](https://github.com/NEORUAA/Glasmio)
- [Jetpack Compose](https://developer.android.com/compose)
- [CAPlayground wallpapers](https://github.com/CAPlayground/wallpapers)
- [Nugget Wallpapers](https://github.com/SerStars/Nugget-Wallpapers)
- [Placard](https://github.com/frs0n/placard), which inspired the layout

## Issues and discussions

- Use [Issues](../../issues) to report bugs. Include your phone, Android version, Karaage version, and steps to reproduce the problem when you can. For a problem with one wallpaper, say where you got it.
- Use [Discussions](../../discussions) for questions, ideas, and feedback. A discussion is a good place to start if you are planning a larger change.

## Contributions

Pull requests are welcome. Keep each one to a single topic, run the unit tests first, and say if it was AI-assisted.
