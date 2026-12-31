<p align="center"><img src="../docs/android-pages.webp" alt="Stash for Android: codes, and passwords as a list or as tiles, with made-up accounts"></p>

<h1 align="center">Stash for Android</h1>

<p align="center">Your passwords and two-factor codes on your phone.<br>
<sub>For Android 11 and newer, on phones with a 64-bit ARM chip. That's nearly all of them. The one for Windows is <a href="../README.md">here</a>.</sub></p>

> [!NOTE]
> This is an early version, so far only tested on a computer. Keep your passwords somewhere else as well for now.

## Get it

1. On your phone, download **[Stash.apk](https://github.com/matisseduffield/stash/releases/download/android-v0.4.0/Stash.apk)** and open it. Android asks once whether your browser may install apps.
2. Open Stash and press **Turn on** at "Look for updates?". When there's a new version, Stash asks, and one press puts it in. Android closes Stash for that, and may ask whether it can show a notice when it's done.

Leave it off and Stash never goes online. Switched on, it asks GitHub once a day whether there's a new version, and nothing else.

Coming from 0.2.0 or older? Download it once by hand and open it. Your passwords stay.

## What it does

- **Codes and passwords side by side**, one press or swipe apart, with the search where your thumb is. Every code says whose it is and counts down its seconds. Press it to copy it. Open a password to see or copy it.
- **Passwords as tiles or as a list** with the username under each name. One press changes it.
- **Bring your passwords in** from a copy of Stash on your PC, or from Bitwarden, 1Password, Chrome, Brave, KeePass and others. You see what's in it before anything is added.
- **Groups** with a colour, which you make yourself or have sorted for you.
- **A check-up** that finds passwords you used twice, short ones and ones that are easy to guess, on the phone itself.
- **Earlier passwords** stay with their entry, and every entry can have another logo or a picture of your own.
- **Fills in** passwords and codes in apps, Brave and Chrome.
- **A backup every day**, once you switch it on: a locked copy in your own Google Drive or a folder you choose, also while Stash is closed. It opens with
  your master password.
- **Encrypted** the same way as on Windows, and opens with your master password or a finger. The lock is a chest that opens, and it can be told to skip that.
- **In step with your PC** through a locked file in your own Google Drive. This needs Stash 1.5.1 or newer on Windows.

## Build it yourself

With a JDK, Rust with the target `aarch64-linux-android`, and Android's SDK with its NDK: `java Build.java <Android SDK> arm64 test`

- `core/` is what Stash for Windows has too, in Rust: `cargo test` checks it. `take.sh ..` takes it over again from the Windows one.
- `app/` is the app, in plain Java. `Build.java` makes it with Google's own tools.
- `pretend/` runs the real app on Android's own code without a phone, and takes pictures: `gradle -p pretend test`
- `trial/` has made-up accounts for that.

### Releases

A release is tagged like `android-v0.4.0` and never marked as the latest one: Stash for Windows looks there for its own. Once `Stash.apk` can be
downloaded, `newest.json` here gets its version, size and SHA-256, and phones with updates switched on find it (`Renew.java`). They only take an app that
is newer and signed with the same key, or with a new one that key has signed for. That key isn't in here. Its certificate's SHA-256 is
`15a97cd77a963d09fd0ccdb80f216f56cf0f248361fb363bdda90d9855d8b004`. From 0.2.2 on that key hands over to
a new one, the kind the Play Store takes: `541905e6bcbd5c1b6e7acd987fdc106524cb8bbba600f3745d49abd08ce968b1`.

## Licence

[MIT](../LICENSE), like the rest. Other people's code is listed in [THIRD-PARTY.txt](THIRD-PARTY.txt).
