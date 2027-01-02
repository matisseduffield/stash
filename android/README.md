<p align="center"><img src="../docs/android-banner.webp" alt="Stash for Android: your passwords and two-factor codes on your phone"></p>

<div align="center">

[<img src="../docs/get-apk.webp" width="276" alt="Download for Android 11 and newer. Early version">](https://github.com/matisseduffield/stash/releases/download/android-v0.5.0/Stash.apk)[<img src="../docs/get-pc.webp" width="276" alt="Stash for Windows and Linux">](../README.md)

</div>

> [!NOTE]
> This is an early version, so far only tested on a computer. Keep your passwords somewhere else as well for now.

<p align="center"><img src="../docs/android-codes.webp" width="415" align="top" alt="Codes: Whose each one is, and the seconds it has left."><img src="../docs/android-groups.webp" width="415" align="top" alt="Groups: Made by you, or sorted for you in one press."><img src="../docs/android-check.webp" width="415" align="top" alt="Check-up: Finds passwords used twice, and weak ones."><img src="../docs/android-fill.webp" width="415" align="top" alt="Fills them in: In apps, and in Brave and Chrome."><img src="../docs/android-backup.webp" width="415" align="top" alt="Backup: A locked copy every day, once you switch it on."><img src="../docs/android-lock.webp" width="415" align="top" alt="Locked: Opens with a finger or your master password."></p>

## And also

- **Passwords as tiles or as a list,** with the username under each name. One press changes it.
- **Moves in** from a copy of Stash on your PC, or from Bitwarden, 1Password, Chrome, Brave, KeePass and others. You see what's in it before anything is added.
- **In step with your PC** through a locked file in your own Google Drive. This needs Stash 1.5.1 or newer on Windows.
- **Earlier passwords** stay with their entry, and every entry can have another logo or a picture of your own.
- **Encrypted** the same way as on Windows. Backups open with your master password too.

## Get it

For Android 11 and newer, on phones with a 64-bit ARM chip. That's nearly all of them.

1. On your phone, download **[Stash.apk](https://github.com/matisseduffield/stash/releases/download/android-v0.5.0/Stash.apk)** and open it. Android asks once whether your browser may install apps.
2. Open Stash and press **Turn on** at "Look for updates?". When there's a new version, Stash asks, and one press puts it in. Android closes Stash for that, and may ask whether it can show a notice when it's done.

Leave it off and Stash never goes online. Switched on, it asks GitHub once a day whether there's a new version, and nothing else.

Coming from 0.2.0 or older? Download it once by hand and open it. Your passwords stay.

## Build it yourself

With a JDK, Rust with the target `aarch64-linux-android`, and Android's SDK with its NDK: `java Build.java <Android SDK> arm64 test`

- `core/` is what Stash for Windows has too, in Rust: `cargo test` checks it. `take.sh ..` takes it over again from the Windows one.
- `app/` is the app, in plain Java. `Build.java` makes it with Google's own tools.
- `pretend/` runs the real app on Android's own code without a phone, and takes pictures: `gradle -p pretend test`
- `trial/` has made-up accounts for that.

### Releases

A release is tagged like `android-v0.5.0` and never marked as the latest one: Stash for Windows looks there for its own. Once `Stash.apk` can be
downloaded, `newest.json` here gets its version, size and SHA-256, and phones with updates switched on find it (`Renew.java`). They only take an app that
is newer and signed with the same key, or with a new one that key has signed for. That key isn't in here. Its certificate's SHA-256 is
`15a97cd77a963d09fd0ccdb80f216f56cf0f248361fb363bdda90d9855d8b004`. From 0.2.2 on that key hands over to
a new one, the kind the Play Store takes: `541905e6bcbd5c1b6e7acd987fdc106524cb8bbba600f3745d49abd08ce968b1`.

## Licence

[MIT](../LICENSE), like the rest. Other people's code is listed in [THIRD-PARTY.txt](THIRD-PARTY.txt).
