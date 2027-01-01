# Alchemy Experiment (Android)

Pre-alpha Android app. It is built on an open-source messenger app and works on
the same network. It is not the official app of that project and is not made or
endorsed by its team.

Based on SimpleX Chat, (c) SimpleX Chat Ltd, AGPL-3.0

License: GNU AGPL-3.0. See the LICENSE file of the upstream project.

## Download

Get the APK from the Releases page. Only the arm64-v8a version is built.

## Install

1. Download the APK to your Android phone.
2. Check the SHA-256 if you want to be sure the file is the one published here:
   `sha256sum <file>.apk` (on a computer) and compare it with the value in the
   release notes.
3. Open the APK and allow installing from this source if Android asks.
4. If you already have an older version of Alchemy Experiment, install the new
   APK over it. Do not uninstall first, or the app data is deleted.

This is a pre-alpha test build. Expect bugs.

## Source code

This repository holds the source code that the 421 APK was built from.

## What is in this repository

- `apps/multiplatform/`: the Android app (Kotlin, Jetpack Compose), with the desktop
  module that the same Gradle project includes.
- `src/`, `cabal.project`, `simplex-chat.cabal`, `scripts/nix/`, `flake.nix`: the
  Haskell source of the core library (`libsimplex.so`) and the files used to build it.
- `scripts/android/`: upstream scripts that fetch or build the prebuilt core libraries.
- `apps/multiplatform/external/nanohttpd/upstream/`: the NanoHttpd sources (a submodule
  upstream), included here as plain files.
- Other upstream folders (docs, tests, packages, bots) are kept as they were.

Not included: the website, the blog, marketing images and the iOS app.

## Native libraries

The Android build does not compile the Haskell core. It links two prebuilt libraries,
`libsimplex.so` and `libsupport.so`, which must be placed here:

```
apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a/libsimplex.so
apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a/libsupport.so
```

That folder is ignored by git, so the libraries are not stored in this repository.
The small library `libapp-lib.so` is compiled from
`apps/multiplatform/common/src/commonMain/cpp/android/simplex-api.c` by the Android build.

Two ways to get the two libraries:

1. From the official upstream release (the libraries used for this app are
   byte-identical to these):

```
mkdir -p /tmp/simplex-official && cd /tmp/simplex-official
curl -L -o simplex-aarch64.apk https://github.com/simplex-chat/simplex-chat/releases/download/v7.1.10/simplex-aarch64.apk
sha256sum simplex-aarch64.apk
unzip -o simplex-aarch64.apk 'lib/arm64-v8a/libsimplex.so' 'lib/arm64-v8a/libsupport.so'
mkdir -p <repo>/apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a
cp lib/arm64-v8a/libsimplex.so lib/arm64-v8a/libsupport.so <repo>/apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a/
sha256sum <repo>/apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a/*.so
```

   Expected SHA-256:
   - `simplex-aarch64.apk`: `8240ff68c2ee53fc87d198150000875d2b5167af8fa830ea3283de0fa1ccac62`
   - `libsimplex.so`: `133e748ac2b5fb8fa54899553226356107ffe8a0f7d66255b7e66cdbbe5bee7e`
   - `libsupport.so`: `acbabf60244517ec227f84afdbb166c7f2d00e31274d229bbba70926ff240f36`

2. Build them from the included Haskell source with Nix, as the upstream script
   `scripts/android/build-android.sh` does (`nix build .#hydraJobs.x86_64-linux.aarch64-android:lib:simplex-chat`
   and `...:lib:support`). This was not tested for this copy.

## Build

Needs JDK 17, Android SDK with platform 36 and build-tools, and Android NDK 23.1.7779620.
Gradle 8.12 is downloaded by the included wrapper.

```
cd apps/multiplatform
./gradlew --no-daemon -Pandroid.injected.build.abi=arm64-v8a :android:assembleFossDebug
```

The APK is written under `android/build/`.

Desktop unit tests of the app's own code:

```
cd apps/multiplatform
./gradlew :common:desktopTest --tests 'chat.simplex.common.alchemyexperiment.*'
```

## Signing

No keystore, keystore path or password is stored in this repository. Debug builds use
the default Android debug key. Release builds are unsigned unless signing is given on
the command line.
