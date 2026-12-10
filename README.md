# ZyroPlayer

```{=html}
<p align="center">
```
`<strong>`{=html}A modern Android media player for local video and
music.`</strong>`{=html}
```{=html}
</p>
```
```{=html}
<p align="center">
```
`<a href="https://github.com/mirshahi4312/Zyro-Player/raw/refs/heads/main/app/src/ZyroPlayer.apk">`{=html}
`<strong>`{=html}⬇️ Download ZyroPlayer APK`</strong>`{=html}
`</a>`{=html}  · 
`<a href="https://github.com/mirshahi4312/Zyro-Player">`{=html} View
source code `</a>`{=html}
```{=html}
</p>
```

------------------------------------------------------------------------

## About

ZyroPlayer is an Android media player project built with Kotlin and
Jetpack Compose. It brings local video and music browsing, playback, and
media-library features into one application.

The project is under active development. Features and compatibility may
change as the app is improved and tested on more devices.

## Current capabilities

Based on the current source code, the project includes:

-   Browse local video and audio media.
-   Dedicated video and music sections.
-   Media playback powered by AndroidX Media3.
-   Playlist-related screens and local data components.
-   Playback service integration for background audio playback and media
    sessions.
-   User settings and persisted preferences.
-   Room database components for local app data.
-   Android media permissions, including support for Android's
    selected-photos-and-videos access model.

> **Development note:** The APK is an early build shared for testing.
> Playback stability and device compatibility are still being validated.
> Please report crashes or playback problems through GitHub Issues.

## Download and install

1.  Download the APK using the button above.
2.  Open the downloaded `ZyroPlayer.apk` file on your Android device.
3.  If Android asks, allow your browser or file manager to install apps
    from that source.
4.  Follow the installation prompt.

Only install APKs you trust. Android may show a security warning because
this APK is distributed outside the Google Play Store.

## Requirements

-   Android 7.0 (API 24) or later.
-   Media access permission to browse local files.
-   Device support for the media formats you want to play.

## Tech stack

-   **Language:** Kotlin
-   **UI:** Jetpack Compose
-   **Playback:** AndroidX Media3
-   **Local data:** Room
-   **Preferences:** DataStore
-   **Async work:** Kotlin Coroutines
-   **Build system:** Gradle with Kotlin DSL

## Build from source

1.  Clone this repository:

    ``` bash
    git clone https://github.com/mirshahi4312/Zyro-Player.git
    ```

2.  Open the project in Android Studio.

3.  Allow Gradle to sync and download the required dependencies.

4.  Select the `app` run configuration and build or run the application.

To build a debug APK from the project root:

``` bash
./gradlew assembleDebug
```

The generated APK is normally available at:

``` text
app/build/outputs/apk/debug/app-debug.apk
```

## Report a bug or request a feature

When reporting an issue, include:

-   Your device model and Android version.
-   Steps to reproduce the problem.
-   What you expected to happen.
-   What actually happened.
-   Relevant screenshots or logs, if available.

[Open an issue](https://github.com/mirshahi4312/Zyro-Player/issues)

## Project status

ZyroPlayer is a work in progress. The source code and APK are shared for
development, evaluation, and testing. Not every device, media format, or
playback scenario has been verified.

## License

A license has not yet been added to this repository. Until a license is
included, do not assume that the code is available for unrestricted
reuse, redistribution, or modification.

------------------------------------------------------------------------

```{=html}
<p align="center">
```
Made with Kotlin · Built for Android
```{=html}
</p>
```
