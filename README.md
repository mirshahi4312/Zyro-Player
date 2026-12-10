ZyroPlayer
A modern Android media player for browsing and playing video and music stored on your device.
⬇️ Download
Download ZyroPlayer APK
The APK is stored at app/src/ZyroPlayer.apk.
About
ZyroPlayer is an Android media player project built with Kotlin and Jetpack Compose. It brings local video and music browsing, playback, and media-library features into one application.
The project is under active development. Features and compatibility may change as the app is improved and tested on more devices.
Current capabilities
Browse local video and audio media.
Dedicated video and music sections.
Media playback powered by AndroidX Media3.
Playlist-related screens and local data components.
Playback service integration for background audio playback and media sessions.
User settings and persisted preferences.
Room database components for local app data.
Android media permissions, including support for Android's selected-photos-and-videos access model.
Development status: This APK is an early build shared for testing. Playback stability and device compatibility are still being validated. Please report crashes or playback problems through GitHub Issues.
Installation
Tap Download ZyroPlayer APK above.
Open the downloaded ZyroPlayer.apk file.
If Android asks, allow your browser or file manager to install apps from that source.
Follow the installation prompt.
Only install APKs you trust. Android may show a security warning because this APK is distributed outside the Google Play Store.
Requirements
Android 7.0 (API 24) or later.
Media access permission to browse local files.
Device support for the media formats you want to play.
Tech stack
Language: Kotlin
UI: Jetpack Compose
Playback: AndroidX Media3
Local data: Room
Preferences: DataStore
Async work: Kotlin Coroutines
Build system: Gradle with Kotlin DSL
Build from source
Clone the repository:
git clone https://github.com/mirshahi4312/Zyro-Player.git
Open the project in Android Studio, allow Gradle to sync, then build or run the app configuration.
To build a debug APK from the project root:
./gradlew assembleDebug
The generated APK is normally available at app/build/outputs/apk/debug/app-debug.apk.
Report a bug or request a feature
When opening an issue, include your device model and Android version, steps to reproduce the problem, expected and actual results, and screenshots or logs if available.
Open an issue
Project status
ZyroPlayer is a work in progress. The source code and APK are shared for development, evaluation, and testing. Not every device, media format, or playback scenario has been verified.
License
No license file has been added yet. Until a license is added, do not assume the code is available for unrestricted reuse, redistribution, or modification.
