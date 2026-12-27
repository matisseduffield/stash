<p align="center"><img src="assets/icon.png" width="96" alt=""></p>
<h1 align="center">Stash</h1>
<p align="center">Passwords and two-factor codes in a small popup on the Windows taskbar.</p>
<p align="center"><img src="docs/popup.png" width="344" alt="Stash's popup"></p>

**Download:** `Stash.exe` from the [latest release](https://github.com/matisseduffield/stash/releases/latest). It isn't signed, so Windows may warn
the first time: choose More info, then Run anyway.

 Click the icon (or press Ctrl+Alt+2), type a few letters, press
Enter: the password is copied. Press Enter again and its code is.

One program, no installer, nothing online. Written in Rust.

<p align="center"><img src="docs/settings.png" width="720" alt="Stash's settings"></p>

## Using it

- **Copy:** click a login for its password, click the numbers for its code. Shift+Enter copies the code straight away,
  Ctrl+Enter the username. Right-click a login (or press →) for the rest: show the password, open the site, groups, edit.
- **Groups:** type a group's whole name and only its logins show. Backspace leaves it. Groups are made in the settings.
- **Settings** (the cog): add, change and remove passwords and codes, groups, import and backup, locking.
- **Matching:** a code goes on the same line as the password for the same site and account. Unclear ones wait under Settings, Codes.

## Bringing things in

Settings, Backup. KeePass, Bitwarden, 1Password, LastPass, Dashlane, Proton Pass, NordPass, Chrome, Edge, Firefox and others, the
usual two-factor apps, and plain CSV or text. You see what was found before anything is added. The files themselves are never changed,
and exports that anyone could read are offered for deletion afterwards.

## Where things are kept

- Everything is in one file, `%APPDATA%\Stash\vault.dat`, encrypted with XChaCha20-Poly1305 under keys made from your master password with
  Argon2id (64 MiB, 3 passes). **Nobody can reset that password.**
- Codes and passwords are sealed separately. "Keep codes unlocked on this PC" stores only the key to the codes, protected by your Windows
  account. Saved passwords always need the master password, and lock again after 15 minutes without use, when Windows locks, or when
  Stash closes.
- Before the first change each day the file is copied to `backups` beside it; the last 10 days are kept, and the first
  and last of each month for a year. The last save is there as well. "Earlier copies" goes back to one. "Save a backup" makes a copy
  anywhere you like. Keep one somewhere other than this PC:
  "Also keep a copy somewhere else" puts one a day in any folder, such as a USB stick or a synced one, and keeps the newest five.
- Copied secrets are left out of clipboard history and wiped after 30 seconds, unless something else was copied since.

Anyone who can run programs as you while Stash is unlocked can read what's in it. That's true of every password manager. Nobody outside the project
has checked the encryption yet; how the file is made is described at the top of `src/vault.rs`.

## Building

Rust 1.95 or newer: `cargo build --release`. The program is `target\release\stash.exe`. `cargo test` runs the checks; those of the window itself only run on Linux.

`STASH_PICTURES=<folder> cargo test pictures -- --ignored` draws the pictures above, with made-up logins.

`STORE_DIR` puts the files somewhere else, for a portable copy.

## Licence

MIT, see `LICENSE`. The code of others that's built in is listed in `THIRD-PARTY.txt`. The font is
Inter (SIL Open Font License, `assets/FONT-LICENSE.txt`). The company logos aren't covered by the licence: they belong to their owners and
are only there to show which site a login is for. `assets/LOGOS.txt` says where they come from.
