# Notes on Stash

A small popup on the Windows taskbar for passwords and two-factor codes. Click the icon (or press Ctrl+Alt+2), type a few letters, press
Enter: the password is copied. Press Enter again and its code is.

One program, no installer, and online only to look for new versions if that's switched on. Written in Rust.

## Using it

- **Copy:** click a login for its password, click the numbers for its code. Shift+Enter copies the code straight away,
  Ctrl+Enter the username. Right-click a login (or press →) for the rest: show the password, open the site, groups, edit.
- **Filling in:** where you sign in, the same keys open a small sheet under the box, with that page's logins. Enter puts the username and
  password in. The next page's code goes the same way.
- **Groups:** type a group's whole name and only its logins show. Backspace leaves it. Groups are made in the settings.
- **Settings** (the cog): add, change and remove passwords and codes, groups, import and backup, locking, how the popup looks and
  opens, your own keys to open it, and what new passwords are made of.
- **Your own logos:** press the icon at the top of a password or code, then "Add your own logo", or drop or paste a picture there. PNG, JPG,
  WebP, BMP and ICO work. It comes by itself for everything with that name. Its small pencil says what else it goes with, such as a
  second name or a site, and removes it. Or put pictures in `%APPDATA%\Stash\logos`, named after what they're for
  (`Acme, Acme Shop, acme.example.png`): they're added the next time you unlock your passwords.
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
- Your own logos are in there too, made small and drawn anew, so they're in every backup. The part with the codes only has the ones a code is
  shown with. Pictures in the `logos` folder stay as they are: anyone who can open your files can see them, and once they're added you can delete them.
  Versions before 1.3.0 open the same file, but leave these logos out when they save it.
- Before the first change each day the file is copied to `backups` beside it; the last 10 days are kept, and the first
  and last of each month for a year. The last save is there as well. "Earlier copies" goes back to one. "Save a backup" makes a copy
  anywhere you like. Keep one somewhere other than this PC:
  "Also keep a copy somewhere else" puts one a day in any folder, such as a USB stick or a synced one, and keeps the newest five,
  or up to 60.
- Copied secrets are left out of clipboard history and wiped after 30 seconds (5 to 60), unless something else was copied since.

Anyone who can run programs as you while Stash is unlocked can read what's in it. That's true of every password manager. Nobody outside the project
has checked the encryption yet; how the file is made is described at the top of `src/vault.rs`.

## Filling in logins

`src/fill.rs` has the rules, `src/boxes.rs` asks Windows (UI Automation, what screen readers use), `src/app/sheet.rs` is the sheet.

- Nothing is typed. The text goes to one box, whatever has the focus by then, and right before that the box is looked at again: still on
  the same page, and hiding what's in it if that's a password.
- The address comes from the browser itself, not from the window's title, and only from a browser whose file is signed. Only the very address
  a login was saved with fills in at once. A neighbour (`signin.` before it) asks the first time, any other address asks every time, one that looks
  like a saved one gets a warning, and a page that isn't encrypted gets nothing. A page inside another page counts by its own address.
- Firefox says where its boxes are only a moment after it was asked for the first time, so that time they're looked at until nothing changes.
- Any other program only gets what was picked for it before. Which that was, and the neighbours that were allowed, is in `filled.dat`, sealed
  with a key of its own from the master password.
- Another copy of the program (`--fill`) puts it in and ends, so that what Windows keeps of the text on its way is gone with it.
- Where someone signs up (`src/app/making.rs`) it's a bar with a new password instead. The page's address, its title and its boxes tell that apart from
  signing in, and with a login saved for that address only the first two count. The new login is saved before the page gets the password, so there's
  never one that isn't in here. The email someone typed there is read and saved with it; if there was none, the bar asks for it next. This is the only
  thing that's ever read from a box.
- "Fill in logins" under General turns it off. Then nothing is ever looked at.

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

## What's new

`CHANGELOG.md` has every version, newest first. It's written once and used three times: About shows the line below the newest heading,
GitHub's release has the whole entry, and `update.txt` gets its short lines from it.

- The heading is `## 0.0.0 · 1 January 2027`, and the line below it says the main thing in at most 60 characters, without markdown.
- Then what someone notices, a line each, about five at most. New things first.
- Small faults aren't listed one by one: "Bug fixes and improvements" covers them. One gets its own line only if people ran into it, or have to do something.

## New versions

A card in the popup asks once how someone wants them: automatically, only to be told, or not at all. Until there's an answer, and after a
no, GitHub is never asked for anything. The About page has a switch for each, and resetting the settings brings the card back. Someone who
answered in Kit isn't asked again here, and a copy from the Microsoft Store has neither card nor switches. With either switch on it asks
GitHub right away and then once a day, for one small text beside the newest release, `update.txt`. GitHub sees the name Stash and an
address, as with any download, and nothing else.

- `renew/` does the work and has no window code: looking, getting, checking, putting in place. `src/app/notice.rs` is what's seen: a
  dot on the icon, a badge on the popup's corner, the page it opens, and the card and switch on the About page.
- With "Update automatically" on, a new version is got and put in place by itself, but only while everything is locked and nothing's open, and not over a
  game or a film. Without internet it tries again later without a word. A version that didn't start isn't tried a second time by itself.
  Kit leaves an app that's running and does this alone, so the two never do it at once.
- Leaving the badge alone changes nothing. **Later** hides it for that version; the About page still has the update. The
  badge comes back with the next version.
- `update.txt` says the version, the size and the SHA-256 of the program, and is signed (ECDSA, P-256, by Windows' own code). The public
  half of the key is `KEYS` in `renew/src/lib.rs`. The other half is only on the PC that makes the releases, where Windows doesn't give
  it out. Another app's text, an older version, or a text or program with one bit changed is refused before anything is run. Windows'
  virus scanner sees it too.
- The new program is put beside the old one, the store, its latest backup and the settings are copied to `previous`, still locked, and the two change names. If the new one doesn't say
  within a minute that it has started, the old one and its files come back. Otherwise the old one stays as `Stash (previous).exe`.
- Stash locks before the new one starts, and waits as long as something's being typed or copied.

A release, on the PC with the key:

1. The tag `v1.2.0` makes GitHub test, build and put up a draft, which nobody else sees. The build's log has the SHA-256 of `Stash.exe`.
2. Download `Stash.exe` from the draft and compare: `Get-FileHash Stash.exe` has to say the same as the log.
3. Sign it with the tool there, which writes `update.txt`, and upload that to the draft.
4. Only then publish the draft as the latest release. Apps look at the latest one only, and one without `update.txt` tells nobody anything.

Stash for Android has its own releases here, tagged `android-v…`. They must never be the latest one, or Stash for Windows finds no `update.txt`.

`cargo test -p renew --features renew/trial` runs the whole of it with programs that take each other's place. With that feature
`RENEW_FROM` and `RENEW_KEY` say whom to ask and which key counts; the real program doesn't have it.

## The links in About

Below the version are the app's page on taskbar.cc, its source code and an address to write to (`src/app/links.rs`, the same file in every app).
The app itself doesn't go online for them: a press hands the address to the browser, or to whatever someone writes mail with. As not every
PC has that, the button then shows the address for a few seconds.

The row below them says what the newest version brought: the first line of `CHANGELOG.md`, which is built into the program. A press
opens the whole list on GitHub. A test holds that the list starts with the version in `Cargo.toml`. While a new version waits, its card
has that place.

## Linux

- `src/linux.rs` and `src/linux` are everything that's only for Linux. Windows' code is as it was: everything else sits behind `cfg`. Words that differ go through `here(windows, linux)`, and the tests see those of Windows.
- The window goes through X11, also on Wayland: only there may a program put its popup beside the bar. Started once more, the app opens its popup, so any desktop can put it on a key.
- Keys are locked with the desktop's keyring (Secret Service). Without one nothing secret is written.
- `linux/pack.py` makes the `.deb` and the `.tar.gz`, `linux/try.sh` installs one and starts it, and `linux/THIRD-PARTY.txt` lists what's built into the program there.
- A release has a tag of its own, `linux-v` and the version, and is never marked as the latest: that's where the apps on Windows look for theirs. GitHub makes a draft with the text in `linux/news.md`. The link in the README goes to that release, so it changes along.

### New versions on Linux

The card, the switches and the code are the same as on Windows, and so is the key. What's different is in `renew/src/linux`:

- The signed text is in this repository: `linux/new/deb.txt` for the package and `linux/new/tar.txt` for the archive. It's only put there
  once the release is public. Without it nobody is told anything.
- Each text names what it's for, "Stash for Linux" or "Stash for Linux, deb", so none of them goes for the other, for another app or for Windows.
- Unpacked somewhere you may write, Stash swaps its own program, as on Windows. The old one stays beside it as `stash (previous)`.
- The `.deb` is the system's. It brings a small program, `renew-stash`, which the system runs as its administrator through `pkexec`. That
  one trusts nothing it's handed: it checks the signature and the sum once more, takes only this app's package and nothing older than
  what's there, and lets `apt-get` install it. As it can do nothing else, whoever sits at the computer isn't asked for a password
  (`allow_active` in the rule that `linux/pack.py` writes). Anyone else is.
- A copy that came some other way, such as a package somebody else made, has neither card nor switches.
- By itself it only happens while nothing of Stash can be seen, nothing fills the screen, and what was copied here last isn't needed anymore.

A release for Linux: the draft's two files are compared with the build's log and signed, each for its own name:
`sign "Stash for Linux" 1.11.1 Stash-1.11.1-linux.tar.gz` and `sign "Stash for Linux, deb" 1.11.1 Stash-1.11.1.deb`. Publish the release, never as the
latest, and only then commit the two texts to `linux/new`.
