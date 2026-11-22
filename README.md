# Isaac Repentance Android — launcher prototype

An experimental Android launcher project exploring a route toward running a user's own copy of **The Binding of Isaac: Repentance+**.

## Current milestone

- Android Studio project using Kotlin and Gradle.
- Android app can select and remember a game folder and an optional mods folder.
- GitHub Actions builds a debug APK and uploads it as a workflow artifact.

## Important: this is not a playable port yet

The app currently **cannot launch the game**. Repentance+ is a Windows game; an ARM Android phone needs a compatible Windows runtime/translation layer and a verified way to start the game. That runtime has not been integrated or validated. Touch controls and Lua mod support are future work.

This repository does not contain game binaries, game assets, Steam files, or third-party runtime binaries. Use only a game copy you are legally entitled to use. Do not upload proprietary game files here.

## Build

Open the repository in Android Studio, or let the GitHub Actions workflow build it. A successful workflow run uploads `app-debug.apk` as an artifact.
