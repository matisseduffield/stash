# Notes on Stash

A small popup on the Windows taskbar for passwords and two-factor codes. Click the icon (or press Ctrl+Alt+2), type a few letters, press
Enter: the password is copied. Press Enter again and its code is.

One program, no installer, nothing online. Written in Rust.

## Using it

- **Copy:** click a login for its password, click the numbers for its code. Shift+Enter copies the code straight away,
  Ctrl+Enter the username. Right-click a login (or press →) for the rest: show the password, open the site, groups, edit.
- **Groups:** type a group's whole name and only its logins show. Backspace leaves it. Groups are made in the settings.
- **Settings** (the cog): add, change and remove passwords and codes, groups, import and backup, locking, how the popup looks and
  opens, your own keys to open it, and what new passwords are made of. Rarer ones are under "Advanced options" in each section.
- **Matching:** a code goes on the same line as the password for the same site and account. Unclear ones wait under Settings, Codes.

## Bringing things in

Settings, Backup. KeePass, Bitwarden, 1Password, LastPass, Dashlane, Proton Pass, NordPass, Chrome, Edge, Firefox and others, the
usual two-factor apps, and plain CSV or text. You see what was found before anything is added. The files themselves are never changed,
and exports that anyone could read are offered for deletion afterwards.

## Where things are kept

- Everything is in one file, `%APPDATA%\Stash\vault.dat`, encrypted with XChaCha20-Poly1305 under keys made from your master password with
  Argon2id (64 MiB, 3 passes). **Nobody can reset that password.**
- Codes and passwords are sealed separately. "Keep codes unlocked on this PC" stores only the key to the codes, protected by your Windows
  account. Saved passwords always need the master password, and lock again after 15 minutes without use (1 to 60), when Windows
  locks, or when Stash closes. They can also lock each time the popup closes.
- Before the first change each day the file is copied to `backups` beside it; the last 10 days are kept, and the first
  and last of each month for a year. The last save is there as well. "Earlier copies" goes back to one. "Save a backup" makes a copy
  anywhere you like. Keep one somewhere other than this PC:
  "Also keep a copy somewhere else" puts one a day in any folder, such as a USB stick or a synced one, and keeps the newest five,
  or up to 60.
- Copied secrets are left out of clipboard history and wiped after 30 seconds (5 to 60), unless something else was copied since.

Anyone who can run programs as you while Stash is unlocked can read what's in it. That's true of every password manager. Nobody outside the project
has checked the encryption yet; how the file is made is described at the top of `src/vault.rs`.

## Windows' own taskbar, and others

`src/taskbar.rs` finds out whose bar is in use. With Windows' own the popup stays 8 px from it, also on a small screen, from under the ^ arrow, and with a bar that hides by itself or sits on another edge. White parts of the icon turn dark on a light bar. If the icon is under the ^ arrow, one message says so, once ever (`tip-shown` beside the settings). With another bar, such as Smooth, none of that counts: the popup stands on the bar and the icon stays as it was.

`src/watch.rs`: a popup that Windows never gave the focus goes when someone clicks beside it or another program comes to the front. It looks only until it has the focus or is closed.

## Building

Rust 1.95 or newer: `cargo build --release`. The program is `target\release\stash.exe`. `cargo test` runs the checks.
The checks never touch the clipboard, the registry or the copy that is in use.
`STASH_PICTURES=<folder> cargo test pictures -- --ignored` draws the pages.

`stash.exe --quit` stops the one that is running, unless something in it isn't saved yet.

`STORE_DIR` puts the files somewhere else, for a portable copy.

Logos: Dashboard Icons (Apache-2.0), SVG Logos and Simple Icons (CC0), and sites' own icons. They belong to their companies.
Font: Inter (SIL Open Font License).

In the moving picture on the page, the app's own code drew its windows, with made-up content. The desktop, pointer and captions were drawn around them, and some waits are shorter than in real life. It isn't a recording of a screen.
