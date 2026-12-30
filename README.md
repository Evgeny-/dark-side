<div align="center">

<img src="docs/icon.webp" width="96" alt="">

# Dark Side

Makes an Android screen darker than its lowest brightness.<br>
Plain black, no red tint, zero telemetry.

**[Download the APK](https://github.com/Evgeny-/dark-side/releases/latest)** · Android 13+ · 250 KB

<img src="docs/dark-side.webp" width="300" alt="The moon slides over the sun and the whole screen gets darker">

</div>

## How it works

Android's brightness slider has a floor, and so does Extra dim. Dark Side goes lower by laying a see-through black layer over the whole screen.

- **Less light, for real.** OLED pixels make their own light, so a darker pixel glows less.
- **It adds up.** The layer sits on top of Extra dim and Night Light and takes away up to 85% more.
- **Nothing gets in the way.** It covers the status bar and the lock screen too, and touches pass through. That is what the accessibility access is for.

Turn it on by schedule, from a notification or from Quick Settings. To set the strength, turn the ring or drag the moon.

Too dark to see? Restart the phone, and dimming is off.

## Privacy

The app has no internet permission and collects nothing. It can't read your screen, your typing or your taps. [A test](app/src/test/java/io/evgeny/darkside/PrivacyTest.java) fails the build if that ever changes.

## Install

1. Download the [APK](https://github.com/Evgeny-/dark-side/releases/latest) and open it.
2. In the app, tap **Open settings** and turn on **Dark Side** in Accessibility settings.

If Android says **Restricted setting**, open Settings → Apps → Dark Side → ⋮ → **Allow restricted settings** ([Google's help](https://support.google.com/android/answer/12623953)).

<details>
<summary><b>The part nobody reads</b></summary>

**Why not an ordinary overlay?** Android blocks touches under one that is darker than 80%, and it can't cover the status bar. A layer drawn by an accessibility service has neither limit. The service is [set up](app/src/main/res/xml/dim_service.xml) to draw and nothing else.

**Known limits.** The layer shows up in screenshots. Advanced Protection in Android 17 blocks apps like this one. From 2027 Android will make you [allow unverified developers](https://support.google.com/android/answer/17588095) once and wait 24 hours before installing.

**Is the APK built from this code?** GitHub Actions builds and signs every release, and you can check it:

```sh
gh attestation verify dark-side-*.apk --repo Evgeny-/dark-side
```

**Build it yourself.** You need JDK 17+ and the Android SDK, or just Android Studio. The debug version installs next to the released one.

```sh
./gradlew installDebug
./gradlew testDebugUnitTest   # no phone needed
```

**The eclipse** is one [shader](app/src/main/res/raw/eclipse.agsl). The moon's craters come from [a script](design/bake-moon.py), so no real moon was harmed.

**Not mine:** the digits and the question mark are [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) ([OFL 1.1](app/src/main/res/raw/digits_font_license.txt)), the help icons are [Material Symbols](https://github.com/google/material-design-icons) ([Apache 2.0](app/src/main/res/raw/icons_license.txt)).

</details>

[MIT](LICENSE) · [Privacy policy](PRIVACY.md) · me@evgeny.io
