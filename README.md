<p align="center"><img src="docs/banner.webp" alt="Stash: passwords and two-factor codes, one click away"></p>

<p align="center"><b><a href="https://github.com/matisseduffield/stash/releases/latest/download/Stash.exe">Download for Windows</a></b><br>
<sub>One small program. No installer, no account, nothing online.</sub></p>

- **Fast.** Press Ctrl+Alt+2, type a few letters, press Enter: the password is copied. Enter again copies the code.
- **Encrypted.** Everything stays in one file on your PC, locked with your master password.
- **Easy to move to.** Brings in logins from Chrome, Bitwarden, 1Password, KeePass and many others.
- **Backed up.** Keeps daily copies, and can put one on a USB stick or in a synced folder.

<p align="center"><img src="docs/settings.png" width="760" alt="Stash's settings"></p>

> [!IMPORTANT]
> Nobody can reset your master password, and the encryption hasn't been checked by an outside expert yet. [How it works](docs/notes.md#where-things-are-kept)

Windows may warn the first time, because the program isn't signed: choose **More info**, then **Run anyway**.

## Build it yourself

With Rust 1.95 or newer: `cargo build --release`. More in the [notes](docs/notes.md).

## Licence

[MIT](LICENSE). Company logos belong to their owners ([credits](assets/LOGO-CREDITS.txt)). Other people's code is listed in [THIRD-PARTY.txt](THIRD-PARTY.txt).
