<p align="center"><img src="../docs/android-pages.webp" alt="Stash for Android: codes, passwords and one entry, with made-up accounts"></p>

<h1 align="center">Stash for Android</h1>

<p align="center">Your passwords and two-factor codes on your phone.<br>
<sub>For Android 11 and newer, on phones with a 64-bit ARM chip. That's nearly all of them. The one for Windows is <a href="../README.md">here</a>.</sub></p>

> [!NOTE]
> This is an early version, so far only tested on a computer. Keep your passwords somewhere else as well for now.

## Get it, with updates

1. Install [Obtainium](https://github.com/ImranR98/Obtainium/releases/latest), a free app that keeps apps from GitHub up to date.
2. On your phone, open **[Stash in Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522cc.taskbar.stash%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fmatisseduffield%252Fstash%2522%252C%2522author%2522%253A%2522matisseduffield%2522%252C%2522name%2522%253A%2522Stash%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Afalse%252C%255C%2522fallbackToOlderReleases%255C%2522%253Atrue%252C%255C%2522sortMethodChoice%255C%2522%253A%255C%2522date%255C%2522%252C%255C%2522filterReleaseTitlesByRegEx%255C%2522%253A%255C%2522%255EStash%2520for%2520Android%255C%2522%252C%255C%2522versionExtractionRegEx%255C%2522%253A%255C%2522android-v%2528%255B0-9%255D%252B%255C%255C%255C%255C.%255B0-9%255D%252B%255C%255C%255C%255C.%255B0-9%255D%252B%2529%255C%2522%252C%255C%2522matchGroupToUse%255C%2522%253A%255C%25221%255C%2522%252C%255C%2522versionDetection%255C%2522%253Atrue%257D%2522%257D)**, add it and install it.

New versions then come by themselves on Android 12 and newer. Stash never goes online itself: Android doesn't let it, because it doesn't ask to.

Or get `Stash.apk` once from the [releases](https://github.com/matisseduffield/stash/releases) named "Stash for Android". That one doesn't update by itself.

## What it does

- **Codes and passwords in their own tabs.** Press a code to copy it. Open a password to see or copy it.
- **Fills in** passwords and codes in apps, Brave and Chrome.
- **Encrypted** the same way as on Windows, and opens with your master password or a finger.
- **In step with your PC** through a locked file in your own Google Drive. This needs a version of Stash for Windows that isn't out yet.

## Build it yourself

With a JDK, Rust with the target `aarch64-linux-android`, and Android's SDK with its NDK: `java Build.java <Android SDK> arm64 test`

- `core/` is what Stash for Windows has too, in Rust: `cargo test` checks it. `take.sh ..` takes it over again from the Windows one.
- `app/` is the app, in plain Java. `Build.java` makes it with Google's own tools.
- `pretend/` runs the real app on Android's own code without a phone, and takes pictures: `gradle -p pretend test`
- `trial/` has made-up accounts for that.

A release is tagged `android-v0.1.1` and never marked as the latest one: Stash for Windows looks there for its own. Its title starts with
"Stash for Android", which Obtainium looks for. The key that signs it isn't in here. Its certificate's SHA-256 is
`15a97cd77a963d09fd0ccdb80f216f56cf0f248361fb363bdda90d9855d8b004`.

## Licence

[MIT](../LICENSE), like the rest. Other people's code is listed in [THIRD-PARTY.txt](THIRD-PARTY.txt).
