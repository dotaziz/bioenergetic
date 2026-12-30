<p align="center"><img src="docs/brand/logo.svg" alt="Bioenergetic Exercises" width="260"></p>

# Bioenergetic Exercises

An app for Android and desktop that guides people through bioenergetic exercises. A 3D person shows each movement, a calm recorded voice leads it, and short chapters explain the ideas behind it.

It covers the 105 exercises in [*The Way to Vibrant Health*](https://www.amazon.com/Way-Vibrant-Health-Alexander-Lowen/dp/1938485149) by Alexander and Leslie Lowen. All instructions are newly written, with page numbers pointing to the book.

## Download

| System | File |
|---|---|
| Android 8 or newer, 64-bit | [APK](https://github.com/dotaziz/bioenergetic/releases/latest/download/Bioenergetic-android.apk) |
| Windows | [MSI](https://github.com/dotaziz/bioenergetic/releases/latest/download/Bioenergetic-windows.msi) |
| macOS, Apple chips (M1 or newer) | [DMG](https://github.com/dotaziz/bioenergetic/releases/latest/download/Bioenergetic-macos.dmg) |
| Linux | [DEB](https://github.com/dotaziz/bioenergetic/releases/latest/download/Bioenergetic-linux.deb) for Ubuntu and Debian, [RPM](https://github.com/dotaziz/bioenergetic/releases/latest/download/Bioenergetic-linux.rpm) for Fedora |

On Windows, the 3D guide needs a graphics driver with Vulkan, which most computers from the last ten years have. Without it the app still opens, but the guide is not shown.

These are early test versions, and a store has not signed them, so your system will warn you before opening them. On Android, uninstall an older download before installing a newer one. That also removes your settings and notes. [All versions](https://github.com/dotaziz/bioenergetic/releases)

## A look inside

| Today | Exercises | Your plan |
|:---:|:---:|:---:|
| <img src="docs/images/today.webp" width="240" alt="The Today page, with the 3D guide standing above questions about how you feel and how long you have"> | <img src="docs/images/exercises.webp" width="240" alt="Exercise cards in book order, with two chosen for a set"> | <img src="docs/images/plan.webp" width="240" alt="A one hour plan listing its exercises, each with a Swap button"> |
| Say how you feel and how long you have, then start. | Browse or search every exercise, and build your own set. | See what is coming, and swap anything you don't like. |

| For a need | First two weeks | Read |
|:---:|:---:|:---:|
| <img src="docs/images/need.webp" width="240" alt="A session for tight shoulders and neck"> | <img src="docs/images/path.webp" width="240" alt="Fourteen short daily sessions for beginners"> | <img src="docs/images/chapter.webp" width="240" alt="A chapter about grounding"> |
| Ready-made sessions, such as tight shoulders. | A gentle start: grounding, breathing, then the bow. | The ideas in the book, in plain words. |

| You | Settings |
|:---:|:---:|
| <img src="docs/images/you.webp" width="240" alt="A calendar of practice days and private notes"> | <img src="docs/images/settings.webp" width="240" alt="Settings for sound, voice, pace, vibration, reminder, colours and text size"> |
| A record of the days you practised, without streaks or scores. | Voice, nature sounds, pace, reminder, colours and text size. |

### On a computer

<img src="docs/images/desktop.webp" width="720" alt="The desktop app: the 3D guide on the left, the Today page on the right">

The guide stands beside the page and stays in view. A narrow window looks like the phone. The desktop app has been run on Linux only so far.

## What it does

- **Guides you live.** The guide moves in real time, so you can turn them to see the movement from any side. You choose their body, skin, face, hair and clothes.
- **Fits your time.** Sessions of 15 minutes, 30 minutes, 1 hour or 2 hours, or the whole book over many sittings.
- **Explains why.** Each exercise says what it does, how to do it and what you may feel.
- **Speaks softly.** One recorded voice is built in on the phone and a second can be downloaded. The desktop app includes both. Rain, waves or leaves can play behind it.
- **Works with the screen off.** On the phone, voice only practice can be paused from the lock screen or headphones.
- **Starts with an introduction.** New users learn what bioenergetics is, what it may help with, what to expect and when not to practise.

## Safety

This app is for self-care. It is not medical treatment. **No health professional has checked its safety rules yet.**

- One question about your health leaves unsuitable exercises out of planned sessions.
- Backward arches and stool work are always followed by a forward bend.
- Exercises that need another person never appear in a session for one.
- Every exercise lists its own cautions, and the app says to stop at pain.

## Privacy

No account and no analytics. The Android app has no internet permission. The app itself sends nothing anywhere. Health answers and notes are also left out of the phone's cloud backup.

## Build it

You need JDK 17 or newer and the Android SDK with platform 37.1. The phone needs Android 8 or newer.

```bash
./gradlew :app:assembleDebug        # full build for development
./gradlew :app:assemblePhone        # small build, for trying on a 64-bit phone
adb install -r app/build/outputs/apk/phone/app-phone.apk
```

The desktop app:

```bash
./gradlew :desktop:run                      # run it from the project
./gradlew :desktop:createDistributable      # make an app folder for this system
```

Installers for Windows, Mac and Linux must each be made on that system. [GitHub does this](.github/workflows/build.yml) and publishes them when a version tag such as `v0.1.0` is pushed.

Check your changes:

```bash
./gradlew :core:jvmTest :app:testDebugUnitTest :app:lintDebug :desktop:test
```

## How the project is laid out

| Folder | What is in it |
|---|---|
| `core` | Movement engine, exercise format, session planner and safety rules, in Kotlin Multiplatform |
| `shared` | The screens, sessions and settings, used by both apps (Compose Multiplatform) |
| `app` | The Android app: 3D guide, reminder and voice only practice |
| `desktop` | The desktop app: window, 3D guide and sound |
| `content` | Exercises, chapters, plans, avatar, pictures and recordings |
| `voice-gentle` | The second voice, downloaded through Google Play when someone asks for it |
| `studio` | Command line tool that checks exercises and draws their pictures |
| `tools` | Scripts that build the avatar, voices and nature sounds, run with `uv` |
| `docs` | Plans and guides |

Read more: [app plan](docs/PLAN.md), [writing an exercise](docs/AUTHORING.md), [the avatar](docs/AVATAR.md).

## Credits

- The exercises come from [*The Way to Vibrant Health: A Manual of Bioenergetic Exercises*](https://www.amazon.com/Way-Vibrant-Health-Alexander-Lowen/dp/1938485149) by Alexander Lowen and Leslie Lowen. This app is independent, and the Lowen Foundation has not endorsed it.
- The guide is made from CC0 parts from the MakeHuman community.
- Voices were recorded with [Kokoro](docs/licenses/Kokoro.txt). The typeface is [Hanken Grotesk](docs/licenses/HankenGrotesk-OFL.txt).
- The 3D engine is [Filament](docs/licenses/Filament.txt), through [filament-kmp](https://github.com/Erkko68/filament-kmp) on desktop.
- The desktop app reads recordings with [Concentus](docs/licenses/Concentus.txt).
