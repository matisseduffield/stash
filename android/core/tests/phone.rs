//! The phone's side, in a folder that's thrown away. All made up.
use serde_json::{Value, json};
use stash::{logins::{Login, Passkey, Passwords}, otp::Account, phone::Phone, step::Notebook, vault::{self, Contents, Lock}};
use std::{fs, path::PathBuf};
use zeroize::Zeroizing;

const NOW: u64 = 1_800_000_000;

struct Folder(PathBuf);
impl Folder {
    fn new(name: &str) -> Self {
        let path = std::env::temp_dir().join(format!("stash-phone-{name}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&path);
        Self(path)
    }
}
impl Drop for Folder {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

fn ask(phone: &mut Phone, what: &str, with: Value) -> Value {
    phone.call(what, &with, NOW * 1000).unwrap_or_else(|e| panic!("{what}: {e}"))
}

#[test]
fn from_nothing_to_a_login_with_a_code() {
    let folder = Folder::new("new");
    let mut phone = Phone::new(&folder.0);
    assert_eq!(phone.state(), "new");
    assert!(phone.call("rows", &json!({}), 0).is_err());
    phone.create("made up", NOW).unwrap();
    assert!(phone.create("again", NOW).is_err());
    let key = ask(&mut phone, "save", json!({"title": "GitHub", "username": "alex@example.com", "password": "one", "url": "github.com", "code": "JBSWY3DPEHPK3PXP"}));
    let rows = ask(&mut phone, "rows", json!({}));
    assert_eq!((rows.as_array().unwrap().len(), &rows[0]["name"], rows[0]["code"].as_str().unwrap().len()), (1, &json!("GitHub"), 6));
    // Changing the password keeps the one before.
    ask(&mut phone, "save", json!({"key": key, "title": "GitHub", "username": "alex@example.com", "password": "two", "url": "github.com"}));
    assert_eq!(ask(&mut phone, "entry", json!({"key": key}))["earlier"], 1);
    assert_eq!(phone.password(key.as_str().unwrap()).unwrap().as_str(), "two");
    // Nothing without the password, or with a wrong one. Then with it, and with the keys.
    let keys = phone.keys().unwrap();
    phone.lock();
    assert!(phone.password(key.as_str().unwrap()).is_err() && phone.keys().is_err() && phone.call("rows", &json!({}), 0).is_err());
    assert!(!phone.unlock("Made up").unwrap());
    assert_eq!(phone.state(), "locked");
    assert!(phone.unlock("made up").unwrap());
    phone.lock();
    assert!(phone.unlock_keys(&keys).unwrap());
    assert!(!phone.unlock_keys(&[1; 64]).unwrap());
    // Keys from before a new master password are worth nothing.
    assert!(!phone.change_password("wrong", "newer", NOW).unwrap());
    assert!(phone.change_password("made up", "newer", NOW).unwrap());
    phone.lock();
    assert!(!phone.unlock_keys(&keys).unwrap() && !phone.unlock("made up").unwrap() && phone.unlock("newer").unwrap());
    // Removed, and brought back.
    ask(&mut phone, "remove", json!({"key": key}));
    assert_eq!(ask(&mut phone, "bin", json!({})).as_array().unwrap().len(), 1);
    ask(&mut phone, "restore", json!({"at": 0, "code": false}));
    assert_eq!(phone.password(key.as_str().unwrap()).unwrap().as_str(), "two");
}

#[test]
fn a_copy_from_the_pc_opens_and_then_they_stay_in_step() {
    let folder = Folder::new("copy");
    let (mut contents, mut open) = (Contents::default(), Passwords::default());
    contents.accounts.push(Account::from_key("Discord", "alexplays", "JBSWY3DPEHPK3PXP").unwrap());
    open.logins.push(Login { id: "a".into(), title: "Netflix".into(), username: "alex@example.com".into(), password: Zeroizing::new("p1".into()), url: "https://netflix.com".into(), changed: 5, ..Default::default() });
    let copy = vault::seal(&contents, Some(&open), &Lock::new("made up").unwrap()).unwrap().bytes;
    let mut phone = Phone::new(&folder.0);
    assert!(phone.take(&copy, "wrong", NOW).is_err() && phone.take(b"a picture", "made up", NOW).is_err());
    assert_eq!(phone.state(), "new");
    phone.take(&copy, "made up", NOW).unwrap();
    assert_eq!(ask(&mut phone, "counts", json!({})), json!({"passwords": 1, "codes": 1, "bin": 0}));
    // The PC changes a password, and shows its code.
    let mut pc = Notebook::new("on the PC").unwrap();
    let mut letter = pc.step(None, &mut contents, &mut open, NOW * 1000).unwrap().letter;
    assert!(phone.step(letter.as_deref(), NOW * 1000).is_err());
    // The PC's password is asked for too, and the phone's own isn't it.
    assert_eq!(ask(&mut phone, "read", json!({"text": *pc.code()})), json!({"kind": "link"}));
    assert!(!phone.link(&pc.code(), "made up", "Pixel", letter.as_deref().unwrap()).unwrap());
    assert_eq!(ask(&mut phone, "linked", json!({})), Value::Null);
    assert!(phone.link(&pc.code(), "on the PC", "Pixel", letter.as_deref().unwrap()).unwrap());
    open.logins[0].set_password(Zeroizing::new("p2".into()), NOW + 5);
    letter = pc.step(letter.as_deref(), &mut contents, &mut open, (NOW + 5) * 1000).unwrap().letter;
    let step = phone.step(letter.as_deref(), (NOW + 6) * 1000).unwrap();
    assert!(step.changed);
    assert_eq!(phone.password("a").unwrap().as_str(), "p2");
    // The PC knows it by its name.
    pc.step(step.letter.as_deref(), &mut contents, &mut open, (NOW + 7) * 1000).unwrap();
    assert_eq!(pc.others(), [stash::step::Other { name: "Pixel".into(), kind: "phone".into(), seen: NOW + 6 }]);
    // And back again, also after locking, with the notebook from the disk.
    phone.lock();
    assert!(phone.unlock("made up").unwrap());
    let key = phone.call("save", &json!({"title": "Spotify", "password": "p3"}), (NOW + 9) * 1000).unwrap();
    let back = phone.step(step.letter.as_deref(), (NOW + 10) * 1000).unwrap().letter;
    assert!(pc.step(back.as_deref(), &mut contents, &mut open, (NOW + 11) * 1000).unwrap().changed);
    assert!(open.logins.iter().any(|l| json!(l.id) == key && l.password.as_str() == "p3"));
    // A new master password on the phone takes the notebook along.
    assert!(phone.change_password("made up", "other", NOW + 12).unwrap());
    phone.lock();
    assert!(phone.unlock("other").unwrap());
    assert!(ask(&mut phone, "linked", json!({})).is_u64());
    // Nothing readable in any file.
    for file in fs::read_dir(&folder.0).unwrap().flatten().filter(|f| f.path().is_file()) {
        let bytes = fs::read(file.path()).unwrap();
        assert!(["Netflix", "alex", "p3"].iter().take(2).all(|word| !bytes.windows(word.len()).any(|w| w == word.as_bytes())));
    }
}

#[test]
fn a_code_by_itself_gets_no_password() {
    let folder = Folder::new("code");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let new = json!({"title": "Corner Library", "username": "alex", "password": "", "code": "JBSWY3DPEHPK3PXP"});
    ask(&mut phone, "save", new.clone());
    assert!(phone.call("save", &new, NOW * 1000).unwrap_err().contains("already"));
    let rows = ask(&mut phone, "rows", json!({}));
    assert_eq!((rows.as_array().unwrap().len(), &rows[0]["name"], &rows[0]["login"]), (1, &json!("Corner Library"), &json!(false)));
}

#[test]
fn pages_and_apps_get_only_their_own() {
    let folder = Folder::new("fits");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let github = ask(&mut phone, "save", json!({"title": "GitHub", "password": "a", "url": "https://github.com/login"}));
    ask(&mut phone, "save", json!({"title": "NAB", "password": "b", "url": "nab.com.au"}));
    ask(&mut phone, "save", json!({"title": "No address", "password": "c"}));
    let fits = |phone: &mut Phone, host: &str, app: &str| ask(phone, "fits", json!({"host": host, "app": app})).as_array().unwrap().iter().map(|r| r["name"].as_str().unwrap().to_owned()).collect::<Vec<_>>();
    assert_eq!(fits(&mut phone, "www.github.com", "com.brave.browser"), ["GitHub"]);
    assert_eq!(fits(&mut phone, "ib.nab.com.au", ""), ["NAB"]);
    assert!(fits(&mut phone, "github.com.example.org", "").is_empty() && fits(&mut phone, "", "com.github.android 1").is_empty());
    ask(&mut phone, "remember app", json!({"key": github, "app": "com.github.android 1"}));
    phone.lock();
    assert!(phone.unlock("made up").unwrap());
    assert_eq!(fits(&mut phone, "", "com.github.android 1"), ["GitHub"]);
    // The same name, signed by someone else.
    assert!(fits(&mut phone, "", "com.github.android 2").is_empty());
    // A neighbour is offered, but nothing goes in there before someone said yes, and that holds for that very page only.
    let sure = |phone: &mut Phone, host: &str| ask(phone, "fits", json!({"host": host, "app": ""}))[0]["sure"].clone();
    assert_eq!((sure(&mut phone, "www.github.com"), sure(&mut phone, "gist.github.com")), (json!(true), json!(false)));
    ask(&mut phone, "remember app", json!({"key": github, "app": "com.brave.browser 1", "host": "gist.github.com"}));
    assert_eq!((sure(&mut phone, "gist.github.com"), sure(&mut phone, "other.github.com")), (json!(true), json!(false)));
    assert!(fits(&mut phone, "", "com.brave.browser 1").is_empty() && fits(&mut phone, "", "").is_empty());
    // Not even a yes takes it to someone else's page.
    ask(&mut phone, "remember app", json!({"key": github, "app": "", "host": "github.com.example.org"}));
    assert!(fits(&mut phone, "github.com.example.org", "").is_empty());
}

/// A phone with one login that's linked, and its PC.
fn linked(folder: &Folder) -> (Phone, Notebook, Contents, Passwords, Vec<u8>, String) {
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let key = ask(&mut phone, "save", json!({"title": "GitHub", "username": "alex", "password": "first", "url": "github.com"})).as_str().unwrap().to_owned();
    let mut pc = Notebook::new("on the PC").unwrap();
    let (mut contents, mut open) = (Contents::default(), Passwords::default());
    let letter = pc.step(None, &mut contents, &mut open, NOW * 1000).unwrap().letter.unwrap();
    assert!(phone.link(&pc.code(), "on the PC", "Pixel", &letter).unwrap());
    let letter = phone.step(Some(&letter), NOW * 1000).unwrap().letter.unwrap();
    pc.step(Some(&letter), &mut contents, &mut open, (NOW + 1) * 1000).unwrap();
    (phone, pc, contents, open, letter, key)
}

#[test]
fn a_form_that_was_open_changes_only_what_was_changed_in_it() {
    let folder = Folder::new("form");
    let (mut phone, mut pc, mut contents, mut open, letter, key) = linked(&folder);
    let from = json!({"title": "GitHub", "username": "alex", "password": "first", "url": "github.com", "notes": ""});
    // The form is open when this comes in from the PC.
    open.logins[0].set_password(Zeroizing::new("newer".into()), NOW + 5);
    open.logins[0].notes = Zeroizing::new("from the PC".into());
    let letter = pc.step(Some(&letter), &mut contents, &mut open, (NOW + 5) * 1000).unwrap().letter.unwrap();
    phone.step(Some(&letter), (NOW + 6) * 1000).unwrap();
    phone.call("save", &json!({"key": key, "title": "GitHub", "username": "alex2", "password": "first", "url": "github.com", "notes": "", "from": from}), (NOW + 9) * 1000).unwrap();
    let letter = phone.step(Some(&letter), (NOW + 10) * 1000).unwrap().letter.unwrap();
    pc.step(Some(&letter), &mut contents, &mut open, (NOW + 11) * 1000).unwrap();
    let login = &open.logins[0];
    assert_eq!((login.username.as_str(), login.password.as_str(), login.notes.as_str()), ("alex2", "newer", "from the PC"));
    // What was changed in it counts, and the one from the PC is among the earlier ones.
    phone.call("save", &json!({"key": key, "title": "GitHub", "username": "alex2", "password": "mine", "url": "github.com", "notes": "", "from": from}), (NOW + 12) * 1000).unwrap();
    assert_eq!(phone.password(&key).unwrap().as_str(), "mine");
    assert_eq!(phone.earlier(&key, 0).unwrap().as_str(), "newer");
}

#[test]
fn a_password_changed_on_both_sides_is_told_once() {
    let folder = Folder::new("both");
    let (mut phone, mut pc, mut contents, mut open, letter, key) = linked(&folder);
    open.logins[0].set_password(Zeroizing::new("from the PC".into()), NOW + 5);
    let theirs = pc.step(Some(&letter), &mut contents, &mut open, (NOW + 5) * 1000).unwrap().letter.unwrap();
    phone.call("save", &json!({"key": key, "title": "GitHub", "password": "from the phone"}), (NOW + 6) * 1000).unwrap();
    phone.step(Some(&theirs), (NOW + 7) * 1000).unwrap();
    assert_eq!(ask(&mut phone, "both", json!({})), json!(["GitHub"]));
    assert_eq!(ask(&mut phone, "both", json!({})), json!([]));
    assert_eq!((phone.password(&key).unwrap().as_str(), phone.earlier(&key, 0).unwrap().as_str()), ("from the phone", "from the PC"));
}

#[test]
fn a_new_master_password_is_all_or_nothing() {
    let folder = Folder::new("change");
    let (mut phone, .., key) = linked(&folder);
    ask(&mut phone, "remember app", json!({"key": key, "app": "com.github.android 1"}));
    let is_linked = |phone: &mut Phone| ask(phone, "linked", json!({})).is_u64() && !ask(phone, "fits", json!({"host": "", "app": "com.github.android 1"})).as_array().unwrap().is_empty();
    // No room for one of the files: a folder is in its way.
    for blocked in ["step.dat.new.tmp", "apps.dat.new.tmp", "vault.dat.tmp"] {
        fs::create_dir_all(folder.0.join(blocked)).unwrap();
        assert!(phone.change_password("made up", "newer", NOW + 1).is_err(), "{blocked}");
        fs::remove_dir(folder.0.join(blocked)).unwrap();
        assert_eq!(phone.password(&key).unwrap().as_str(), "first");
        phone.lock();
        assert!(!phone.unlock("newer").unwrap() && phone.unlock("made up").unwrap() && is_linked(&mut phone), "{blocked}");
    }
    // Cut off right after the store was saved, so the rest still waits beside the old ones.
    let old = ["step.dat", "apps.dat"].map(|name| (folder.0.join(name), fs::read(folder.0.join(name)).unwrap()));
    assert!(phone.change_password("made up", "newer", NOW + 2).unwrap());
    phone.lock();
    for (file, bytes) in &old {
        fs::rename(file, file.with_extension("dat.new")).unwrap();
        fs::write(file, bytes).unwrap();
    }
    assert!(!phone.unlock("made up").unwrap() && phone.unlock("newer").unwrap() && is_linked(&mut phone));
    phone.lock();
    assert!(phone.unlock("newer").unwrap() && is_linked(&mut phone));
    assert!(old.iter().all(|(file, _)| !file.with_extension("dat.new").exists()));
}

#[test]
fn a_damaged_store_comes_back_from_its_copies() {
    let folder = Folder::new("damaged");
    let (mut phone, .., key) = linked(&folder);
    let file = vault::file(&folder.0);
    let good = fs::read(&file).unwrap();
    assert!(phone.rescue("made up", NOW * 1000).is_err());
    // In the middle, in the salt, empty, and full of zeros.
    let spoil = |at: usize| { let mut bytes = good.clone(); bytes[at] ^= 1; bytes };
    for (n, bad) in [spoil(good.len() / 2), spoil(12), Vec::new(), vec![0; good.len()]].into_iter().enumerate() {
        phone.lock();
        fs::write(&file, &bad).unwrap();
        assert!(phone.unlock("made up").unwrap_err().contains("damaged"), "{n}");
        assert_eq!(phone.state(), "damaged");
        assert_eq!(phone.rescue("something else", (NOW + 10) * 1000).unwrap(), None);
        assert_eq!(fs::read(&file).unwrap(), bad);
        assert!(phone.rescue("made up", (NOW + 20 + n as u64) * 1000).unwrap().is_some());
        assert_eq!((phone.state(), phone.password(&key).unwrap().as_str()), ("open", "first"));
        assert!(ask(&mut phone, "linked", json!({})).is_u64());
        // The damaged one is still there.
        assert!(bad.is_empty() || vault::spares(&folder.0).iter().any(|spare| fs::read(&spare.path).unwrap() == bad), "{n}");
        phone.lock();
        assert!(phone.unlock("made up").unwrap());
    }
    // Gone altogether, along with the latest copy: the one from earlier that day comes back, and what was written down since with it.
    phone.call("save", &json!({"title": "Spotify", "password": "p3"}), (NOW + 86_400) * 1000).unwrap();
    phone.call("save", &json!({"title": "Netflix", "password": "p4"}), (NOW + 86_460) * 1000).unwrap();
    phone.lock();
    fs::remove_file(&file).unwrap();
    fs::remove_file(vault::backups(&folder.0).join("vault latest.dat")).unwrap();
    assert_eq!(phone.state(), "missing");
    assert!(phone.rescue("made up", (NOW + 90_000) * 1000).unwrap().is_some());
    assert_eq!(ask(&mut phone, "counts", json!({}))["passwords"], 3);
    phone.lock();
    assert!(phone.unlock("made up").unwrap());
    assert_eq!(ask(&mut phone, "counts", json!({}))["passwords"], 3);
    // A fine one is never replaced, whatever is typed.
    phone.lock();
    assert!(!phone.unlock("wrong").unwrap() && phone.state() == "locked" && phone.rescue("wrong", NOW * 1000).is_err() && phone.take(&good, "made up", NOW).is_err());
}

#[test]
fn a_draft_waits_sealed() {
    let folder = Folder::new("draft");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    assert_eq!(ask(&mut phone, "draft", json!({})), Value::Null);
    let draft = json!({"title": "Corner Library", "password": "half typed"});
    ask(&mut phone, "keep draft", json!({"draft": draft}));
    let bytes = fs::read(folder.0.join("draft.dat")).unwrap();
    assert!(!bytes.windows(4).any(|w| w == b"half" || w == b"Corn"));
    phone.lock();
    assert!(phone.call("draft", &json!({}), 0).is_err() && phone.call("keep draft", &json!({"draft": draft}), 0).is_err());
    assert!(phone.unlock("made up").unwrap());
    assert_eq!(ask(&mut phone, "draft", json!({})), draft);
    ask(&mut phone, "drop draft", json!({}));
    assert_eq!(ask(&mut phone, "draft", json!({})), Value::Null);
}

#[test]
fn nothing_typed_beside_a_code_is_dropped() {
    let folder = Folder::new("beside");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    // The name that was typed counts, and what the link knows fills in the rest.
    let link = "otpauth://totp/Discord:alexplays?secret=JBSWY3DPEHPK3PXP&issuer=Discord";
    let key = ask(&mut phone, "save", json!({"title": "My games", "password": "", "code": link}));
    let entry = ask(&mut phone, "entry", json!({"key": key}));
    assert_eq!((&entry["title"], &entry["username"], &entry["login"]), (&json!("My games"), &json!("alexplays"), &json!(false)));
    // Notes on it make it a login, with the same code.
    let from = json!({"title": "My games", "username": "alexplays", "password": "", "url": "", "notes": ""});
    let key = ask(&mut phone, "save", json!({"key": key, "title": "My games", "username": "alexplays", "password": "", "url": "discord.com", "notes": "backup code 1234", "from": from}));
    let entry = ask(&mut phone, "entry", json!({"key": key}));
    assert_eq!((&entry["title"], &entry["notes"], &entry["url"], entry["code"].is_string()), (&json!("My games"), &json!("backup code 1234"), &json!("discord.com"), true));
    assert_eq!(ask(&mut phone, "rows", json!({})).as_array().unwrap().len(), 1);
    // Two codes aren't quietly one, and a link by itself brings its own name.
    let other = "otpauth://totp/Two:b?secret=GEZDGNBVGY3TQOJQ&issuer=Two";
    assert!(phone.call("save", &json!({"title": "GitHub", "password": "one", "code": format!("{link}\n{other}")}), NOW * 1000).unwrap_err().contains("2 codes"));
    let key = ask(&mut phone, "save", json!({"title": "", "password": "", "code": other}));
    assert_eq!(ask(&mut phone, "entry", json!({"key": key}))["title"], "Two");
}

fn vault_of(password: &str, logins: Vec<Login>, contents: Contents) -> Vec<u8> {
    vault::seal(&contents, Some(&Passwords { logins, ..Default::default() }), &Lock::new(password).unwrap()).unwrap().bytes
}

fn login(id: &str, title: &str, user: &str, password: &str, url: &str) -> Login {
    Login { id: id.into(), title: title.into(), username: user.into(), password: Zeroizing::new(password.into()), url: url.into(), ..Default::default() }
}

#[test]
fn a_copy_of_the_pc_comes_in_beside_what_is_here() {
    let folder = Folder::new("comes in");
    let mut phone = Phone::new(&folder.0);
    phone.create("on the phone", NOW).unwrap();
    let mine = ask(&mut phone, "save", json!({"title": "GitHub", "username": "alex", "password": "from the phone", "url": "github.com"}));
    ask(&mut phone, "save", json!({"title": "Only here", "username": "alex", "password": "stays"}));

    let code = Account::typed("Discord", "alex", "JBSWY3DPEHPK3PXP").unwrap();
    let mut contents = Contents { accounts: vec![code.clone()], ..Default::default() };
    contents.links.insert(code.id(), Some("d".into()));
    contents.groups.push(stash::groups::Group { name: "Games".into(), colour: 1, members: ["d".to_owned(), "g".to_owned()].into() });
    let copy = vault_of("on the pc", vec![login("g", "GitHub", "alex", "from the pc", "github.com"), login("d", "Discord", "alex", "two", "discord.com")], contents);

    // It asks for the PC's password, and nothing changes before it's told to.
    assert_eq!(phone.read_file("vault.dat", &copy, None).unwrap()["locked"], true);
    assert_eq!(phone.read_file("vault.dat", &copy, Some("on the phone")).unwrap()["wrong"], true);
    let seen = phone.read_file("vault.dat", &copy, Some("on the pc")).unwrap();
    assert_eq!((&seen["passwords"], &seen["codes"], &seen["different"], &seen["fresh"]), (&json!(1), &json!(1), &json!(1), &json!(1)));
    assert!(!seen.to_string().contains("from the"));
    assert_eq!(ask(&mut phone, "rows", json!({})).as_array().unwrap().len(), 2);

    let done = ask(&mut phone, "bring in", json!({"group": true}));
    assert_eq!((&done["passwords"], &done["codes"], &done["updated"], &done["groups"]), (&json!(1), &json!(1), &json!(0), &json!(1)));
    assert_eq!(phone.password(mine.as_str().unwrap()).unwrap().as_str(), "from the phone");
    // The code sits with its login, and the group has both.
    let rows = ask(&mut phone, "rows", json!({"group": "Games"}));
    assert_eq!(rows.as_array().unwrap().len(), 2);
    assert!(rows.as_array().unwrap().iter().any(|row| row["name"] == "Discord" && row["code"].is_string() && row["login"] == true));

    // Once more there's only the other password left to take, and the one here isn't lost.
    let seen = phone.read_file("vault.dat", &copy, Some("on the pc")).unwrap();
    assert_eq!((&seen["passwords"], &seen["codes"], &seen["different"]), (&json!(0), &json!(0), &json!(1)));
    ask(&mut phone, "bring in", json!({"replace": true}));
    assert_eq!(phone.password(mine.as_str().unwrap()).unwrap().as_str(), "from the pc");
    assert_eq!(ask(&mut phone, "earlier", json!({"key": mine})).as_array().unwrap().len(), 1);
    assert_eq!(phone.earlier(mine.as_str().unwrap(), 0).unwrap().as_str(), "from the phone");
    assert!(phone.earlier(mine.as_str().unwrap(), 1).is_err());
    // What was read is forgotten when it locks.
    phone.read_file("vault.dat", &copy, Some("on the pc")).unwrap();
    phone.lock();
    assert!(phone.unlock("on the phone").unwrap());
    assert!(phone.call("bring in", &json!({}), NOW * 1000).is_err());
}

fn passkey(id: &str) -> Passkey {
    Passkey { id: id.into(), site: "github.com".into(), key: Zeroizing::new(format!("the key of {id}")), ..Default::default() }
}

/// What's in the file itself.
fn there(folder: &Folder, password: &str) -> Vec<Login> {
    vault::open(&fs::read(vault::file(&folder.0)).unwrap(), password).ok().unwrap().1.logins
}

#[test]
fn passkeys_stay_whatever_the_phone_does_with_their_login() {
    let folder = Folder::new("passkeys");
    let with = |id: &str| Login { passkeys: vec![passkey(id)], ..login("g", "GitHub", "alex", "one", "github.com") };
    let mut phone = Phone::new(&folder.0);
    phone.take(&vault_of("made up", vec![with("a")], Contents::default()), "made up", NOW).unwrap();
    assert_eq!(fs::read(vault::file(&folder.0)).unwrap()[7], 3);
    let key = ask(&mut phone, "rows", json!({}))[0]["key"].clone();
    ask(&mut phone, "save", json!({"key": key, "title": "GitHub", "username": "sam", "password": "two", "url": "github.com"}));
    assert!(there(&folder, "made up")[0].username == "sam" && there(&folder, "made up")[0].passkeys == [passkey("a")]);
    ask(&mut phone, "save", json!({"key": key, "title": "GitHub", "username": "alex", "password": "one", "url": "github.com"}));
    // Nothing that's shown or copied out has the key in it.
    for what in ["rows", "entry", "checkup"] {
        assert!(!phone.call(what, &json!({"key": key}), NOW * 1000).is_ok_and(|all| all.to_string().contains("the key of")), "{what}");
    }

    // From a copy, beside the one that's here.
    let copy = vault_of("on the pc", vec![with("b"), Login { passkeys: vec![passkey("c")], ..login("n", "New", "sam", "else", "new.example") }], Contents::default());
    phone.read_file("vault.dat", &copy, Some("on the pc")).unwrap();
    ask(&mut phone, "bring in", json!({}));
    let all: Vec<Vec<String>> = there(&folder, "made up").iter().map(|l| l.passkeys.iter().map(|one| one.id.clone()).collect()).collect();
    assert_eq!(all, [vec!["a", "b"], vec!["c"]]);

    // Into the bin and back, and with another master password.
    ask(&mut phone, "remove", json!({"key": key}));
    assert_eq!(fs::read(vault::file(&folder.0)).unwrap()[7], 3);
    ask(&mut phone, "restore", json!({"at": 0, "code": false}));
    assert!(phone.change_password("made up", "newer", NOW).unwrap());
    phone.lock();
    assert!(phone.unlock("newer").unwrap());
    assert!(there(&folder, "newer").iter().any(|l| l.title == "GitHub" && l.passkeys == [passkey("a"), passkey("b")]));
}

#[test]
fn a_store_from_a_newer_version_waits_for_an_update() {
    let folder = Folder::new("newer");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    ask(&mut phone, "save", json!({"title": "GitHub", "password": "one"}));
    let keys = phone.keys().unwrap();
    phone.lock();
    let file = vault::file(&folder.0);
    let mut bytes = fs::read(&file).unwrap();
    bytes[7] = 4;
    fs::write(&file, &bytes).unwrap();
    for said in [phone.unlock("made up"), phone.unlock_keys(&keys)] {
        assert!(said.unwrap_err().contains("newer Stash"));
        // Not as a damaged one, which an older copy would be put in the place of.
        assert_eq!(phone.state(), "locked");
    }
    assert!(phone.rescue("made up", NOW * 1000).is_err() && fs::read(&file).unwrap() == bytes);
}

#[test]
fn a_file_from_another_app_with_folders() {
    let folder = Folder::new("table");
    let mut phone = Phone::new(&folder.0);
    assert!(phone.read_file("x.csv", b"a", None).is_err());
    phone.create("made up", NOW).unwrap();
    let table = b"folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\nWork,,login,Slack,,,0,slack.com,alex,one,\nHome,,login,Netflix,,,0,netflix.com,alex,two,JBSWY3DPEHPK3PXP\n";
    let seen = phone.read_file("bitwarden.csv", table, None).unwrap();
    assert_eq!((&seen["passwords"], &seen["codes"], &seen["groups"]), (&json!(2), &json!(1), &json!(["Work", "Home"])));
    ask(&mut phone, "bring in", json!({"group": true}));
    let groups = ask(&mut phone, "groups", json!({}));
    assert_eq!((&groups[0]["name"], &groups[0]["many"], &groups[1]["many"]), (&json!("Work"), &json!(1), &json!(1)));
    assert_ne!(groups[0]["colour"], groups[1]["colour"]);
    assert!(phone.read_file("holiday.txt", b"nothing in here", None).is_err());
    // A backup is a store like any other, and opens with the master password.
    let copy = phone.backup().unwrap();
    assert!(vault::is_vault(&copy) && vault::open(&copy, "made up").unwrap().1.logins.len() == 2 && vault::open(&copy, "else").is_err());
}

#[test]
fn groups_come_and_go_and_leave_their_logins() {
    let folder = Folder::new("groups");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let key = ask(&mut phone, "save", json!({"title": "GitHub", "username": "alex", "password": "one", "url": "github.com"}));
    ask(&mut phone, "save", json!({"title": "Corner Bakery", "username": "alex", "password": "two"}));
    ask(&mut phone, "group", json!({"name": "  Side projects "}));
    assert!(phone.call("group", &json!({"name": "side PROJECTS"}), NOW * 1000).is_err());
    assert!(phone.call("group", &json!({"name": " "}), NOW * 1000).is_err());
    ask(&mut phone, "member", json!({"key": key, "name": "Side projects", "on": true}));
    ask(&mut phone, "group", json!({"was": "Side projects", "name": "Projects", "colour": 5}));
    let groups = ask(&mut phone, "groups", json!({"key": key}));
    assert_eq!((&groups[0]["name"], &groups[0]["colour"], &groups[0]["many"], &groups[0]["has"]), (&json!("Projects"), &json!(5), &json!(1), &json!(true)));
    assert_eq!(ask(&mut phone, "rows", json!({"group": "Projects"})).as_array().unwrap().len(), 1);
    ask(&mut phone, "member", json!({"key": key, "name": "Projects", "on": false}));
    ask(&mut phone, "group", json!({"was": "Projects", "name": "Projects", "members": [key]}));
    assert_eq!(ask(&mut phone, "groups", json!({}))[0]["many"], 1);
    ask(&mut phone, "group", json!({"was": "Projects", "name": "Projects", "members": []}));
    assert_eq!(ask(&mut phone, "groups", json!({}))[0]["many"], 0);
    // The known sites sort themselves, and what nobody knows is left out.
    assert_eq!(ask(&mut phone, "sort", json!({})), 1);
    assert_eq!(ask(&mut phone, "sort", json!({})), 0);
    assert_eq!(ask(&mut phone, "rows", json!({"group": "Work"})).as_array().unwrap().len(), 1);
    ask(&mut phone, "ungroup", json!({"name": "Work"}));
    assert_eq!(ask(&mut phone, "rows", json!({})).as_array().unwrap().len(), 2);
}

#[test]
fn the_checkup_names_them_but_tells_no_password() {
    let folder = Folder::new("checkup");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    for (title, password) in [("One", "Rk7#vPq2!xLm9@Tz"), ("Two", "Rk7#vPq2!xLm9@Tz"), ("Three", "abc12"), ("Four", "password123456"), ("Five", "uW4$gHs8^nBc3&Yd")] {
        ask(&mut phone, "save", json!({"title": title, "username": "alex", "password": password}));
    }
    let found = ask(&mut phone, "checkup", json!({}));
    let names = |all: &Value| all.as_array().unwrap().iter().map(|one| one["name"].as_str().unwrap().to_owned()).collect::<Vec<_>>();
    assert_eq!((names(&found["reused"][0]), names(&found["short"]), names(&found["easy"])), (vec!["One".into(), "Two".into()], vec!["Three".into()], vec!["Four".into()]));
    // Out of all that have a password at all.
    ask(&mut phone, "save", json!({"title": "Six", "username": "alex", "password": "", "code": "JBSWY3DPEHPK3PXP"}));
    assert_eq!((found["all"].clone(), ask(&mut phone, "checkup", json!({}))["all"].clone()), (json!(5), json!(5)));
    assert!(!found.to_string().contains("Rk7#") && !found.to_string().contains("abc12"));
}

#[test]
fn a_logo_is_picked_or_ones_own() {
    let folder = Folder::new("logo");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let key = ask(&mut phone, "save", json!({"title": "Corner Bakery", "username": "alex", "password": "one", "code": "JBSWY3DPEHPK3PXP"}));
    assert!(ask(&mut phone, "rows", json!({}))[0]["icon"].is_null());
    let found = ask(&mut phone, "logos", json!({"search": "netflix"}));
    let icon = found["logos"][0].clone();
    assert_eq!(ask(&mut phone, "label", json!({"icon": icon})).as_str().unwrap().to_lowercase(), "netflix");
    // The form shows it before it's saved, and only saving keeps it. Without a pick the logo stays what it was.
    let kept = ask(&mut phone, "kept", json!({"icon": icon}));
    let save = |logo: Value| json!({"key": key, "title": "Corner Bakery", "username": "alex", "password": "one", "logo": logo});
    assert_eq!(ask(&mut phone, "look", json!({"key": key, "title": "Corner Bakery", "logo": kept}))["icon"], icon);
    assert!(ask(&mut phone, "rows", json!({}))[0]["icon"].is_null());
    ask(&mut phone, "save", save(kept.clone()));
    assert_eq!(ask(&mut phone, "rows", json!({}))[0]["icon"], icon);
    ask(&mut phone, "save", save(Value::Null));
    assert_eq!(ask(&mut phone, "look", json!({"key": key, "title": "Corner Bakery"}))["icon"], icon);
    // With none picked it goes by the name that's typed, also for its code.
    assert_eq!(ask(&mut phone, "look", json!({"key": "", "title": "Netflix"})), json!({"icon": icon, "named": true}));
    ask(&mut phone, "save", save(json!("")));
    assert!(ask(&mut phone, "rows", json!({}))[0]["icon"].is_null());
    // A code by itself, new and then changed.
    let code = ask(&mut phone, "save", json!({"title": "Corner Shop", "username": "", "password": "", "code": "GEZDGNBVGY3TQOJQ", "logo": kept}));
    assert_eq!(ask(&mut phone, "entry", json!({"key": code}))["icon"], icon);
    ask(&mut phone, "save", json!({"key": code, "title": "Corner Shop", "username": "", "password": "", "logo": ""}));
    assert!(ask(&mut phone, "entry", json!({"key": code}))["icon"].is_null());
    ask(&mut phone, "remove", json!({"key": code}));

    let mut picture = std::io::Cursor::new(Vec::new());
    image::RgbaImage::from_fn(200, 120, |x, _| image::Rgba([x as u8, 90, 40, 255])).write_to(&mut picture, image::ImageFormat::Png).unwrap();
    phone.add_logo(key.as_str().unwrap(), picture.get_ref(), NOW).unwrap();
    assert!(phone.add_logo(key.as_str().unwrap(), b"no picture", NOW).is_err());
    let own = ask(&mut phone, "logos", json!({}))["own"][0].clone();
    assert_eq!(ask(&mut phone, "rows", json!({}))[0]["icon"], own);
    assert_eq!(ask(&mut phone, "label", json!({"icon": own})), "Corner Bakery");
    // It goes by itself with another of that name, and is gone from both once it's thrown away.
    ask(&mut phone, "save", json!({"title": "Corner Bakery", "username": "sam", "password": "two"}));
    assert!(ask(&mut phone, "rows", json!({})).as_array().unwrap().iter().all(|row| row["icon"] == own));
    ask(&mut phone, "drop logo", json!({"icon": own}));
    assert!(ask(&mut phone, "rows", json!({})).as_array().unwrap().iter().all(|row| row["icon"].is_null()));
}

#[test]
fn two_with_the_same_name_are_told_apart() {
    let folder = Folder::new("same");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let code = |who: &str, secret: &str| format!("otpauth://totp/{who}?secret={secret}&issuer=Discord");
    ask(&mut phone, "save", json!({"title": "Discord", "username": "alexplays", "password": "one", "url": "discord.com", "code": "JBSWY3DPEHPK3PXP"}));
    ask(&mut phone, "save", json!({"title": "", "username": "", "password": "", "url": "", "code": code("alex.work", "GEZDGNBVGY3TQOJQ")}));
    ask(&mut phone, "save", json!({"title": "GitHub", "username": "alexplays", "password": "two", "url": "github.com", "code": "MZXW6YTBOI======"}));
    let told = |phone: &mut Phone, with: Value| -> Vec<(String, String)> {
        let mut out: Vec<_> = ask(phone, "rows", with).as_array().unwrap().iter().map(|row| (row["name"].as_str().unwrap().to_owned(), row["apart"].as_str().unwrap().to_owned())).collect();
        out.sort();
        out
    };
    let pair = |name: &str, apart: &str| (name.to_owned(), apart.to_owned());
    assert_eq!(told(&mut phone, json!({"only": "codes"})), [pair("Discord", "alex.work"), pair("Discord", "alexplays"), pair("GitHub", "")]);
    // One that's looked for keeps it.
    assert_eq!(told(&mut phone, json!({"only": "codes", "search": "work"})), [pair("Discord", "alex.work")]);
    // Only one of the two is a password, so there it's alone.
    assert_eq!(told(&mut phone, json!({"only": "passwords"})), [pair("Discord", ""), pair("GitHub", "")]);
    // A login without a username says what its code does.
    ask(&mut phone, "save", json!({"title": "Slack", "username": "", "password": "x", "url": "slack.com", "code": "otpauth://totp/Slack:sam?secret=KRSXG5CTMVRXEZLU&issuer=Slack"}));
    assert_eq!(ask(&mut phone, "rows", json!({"only": "codes", "search": "slack"}))[0]["user"], "sam");
    // The same person twice: the site tells, and with that the same too, the group. Without any of them there's nothing to say.
    for url in ["one.example", "two.example", "", ""] {
        ask(&mut phone, "save", json!({"title": "Shop", "username": "alex", "password": url, "url": url}));
    }
    assert_eq!(told(&mut phone, json!({"only": "passwords", "search": "shop"})), [pair("Shop", ""), pair("Shop", ""), pair("Shop", "one.example"), pair("Shop", "two.example")]);
}

#[test]
fn an_old_master_password_never_undoes_the_new_one() {
    let folder = Folder::new("undone");
    let (mut phone, ..) = linked(&folder);
    let latest = vault::backups(&folder.0).join("vault latest.dat");
    let before = fs::read(&latest).unwrap();
    // If it can't be saved, the copy is back where it was.
    fs::create_dir_all(folder.0.join("vault.dat.tmp")).unwrap();
    assert!(phone.change_password("made up", "newer", NOW + 100).is_err() && fs::read(&latest).unwrap() == before);
    fs::remove_dir(folder.0.join("vault.dat.tmp")).unwrap();
    // Cut off once the store is saved: whatever is written as the latest copy after that isn't there yet.
    fs::create_dir_all(vault::backups(&folder.0).join("vault latest.dat.tmp")).unwrap();
    assert!(phone.change_password("made up", "newer", NOW + 101).unwrap());
    fs::remove_dir(vault::backups(&folder.0).join("vault latest.dat.tmp")).unwrap();
    assert!(!latest.exists());
    phone.lock();
    let mut phone = Phone::new(&folder.0);
    assert!(!phone.unlock("made up").unwrap() && phone.state() == "locked" && phone.rescue("made up", (NOW + 200) * 1000).is_err());
    assert!(phone.unlock("newer").unwrap());
    // The one from before is still among the copies.
    assert!(vault::spares(&folder.0).iter().any(|spare| fs::read(&spare.path).unwrap() == before));
}

#[test]
fn an_older_notebook_never_goes_over_a_newer_copy() {
    let folder = Folder::new("ahead");
    let (mut phone, mut pc, mut contents, mut open, letter, key) = linked(&folder);
    // The store was saved and the notebook wasn't.
    fs::create_dir_all(folder.0.join("step.dat.tmp")).unwrap();
    phone.call("save", &json!({"key": key, "title": "GitHub", "username": "alex", "password": "the newest", "url": "github.com"}), (NOW + 50) * 1000).unwrap();
    phone.call("save", &json!({"title": "Only here", "password": "x"}), (NOW + 51) * 1000).unwrap();
    fs::remove_dir(folder.0.join("step.dat.tmp")).unwrap();
    phone.lock();
    let mut bytes = fs::read(vault::file(&folder.0)).unwrap();
    let middle = bytes.len() / 2;
    bytes[middle] ^= 1;
    fs::write(vault::file(&folder.0), bytes).unwrap();
    let mut phone = Phone::new(&folder.0);
    assert!(phone.unlock("made up").is_err() && phone.rescue("made up", (NOW + 60) * 1000).unwrap().is_some());
    assert_eq!((phone.password(&key).unwrap().as_str(), phone.earlier(&key, 0).unwrap().as_str()), ("the newest", "first"));
    // The next look tells the PC.
    let letter = phone.step(Some(&letter), (NOW + 70) * 1000).unwrap().letter.unwrap();
    pc.step(Some(&letter), &mut contents, &mut open, (NOW + 71) * 1000).unwrap();
    assert_eq!((open.logins.len(), open.logins.iter().find(|one| one.title == "GitHub").unwrap().password.as_str()), (2, "the newest"));
    assert_eq!(ask(&mut phone, "counts", json!({}))["passwords"], 2);
}

#[test]
fn an_older_copy_still_gets_what_came_from_the_pc() {
    let folder = Folder::new("behind");
    let (mut phone, mut pc, mut contents, mut open, letter, key) = linked(&folder);
    // The next day something is changed here, so there's a copy from before that, and then only the PC changes something.
    phone.call("save", &json!({"title": "Spotify", "password": "x"}), (NOW + 86_400) * 1000).unwrap();
    let letter = phone.step(Some(&letter), (NOW + 86_401) * 1000).unwrap().letter.unwrap();
    pc.step(Some(&letter), &mut contents, &mut open, (NOW + 86_402) * 1000).unwrap();
    open.logins.iter_mut().find(|one| one.title == "GitHub").unwrap().set_password(Zeroizing::new("from the PC".into()), NOW + 90_000);
    let letter = pc.step(None, &mut contents, &mut open, (NOW + 90_000) * 1000).unwrap().letter.unwrap();
    phone.step(Some(&letter), (NOW + 90_010) * 1000).unwrap();
    phone.lock();
    fs::remove_file(vault::file(&folder.0)).unwrap();
    fs::remove_file(vault::backups(&folder.0).join("vault latest.dat")).unwrap();
    assert!(phone.rescue("made up", (NOW + 90_100) * 1000).unwrap().is_some());
    assert_eq!((phone.password(&key).unwrap().as_str(), ask(&mut phone, "counts", json!({}))["passwords"].as_u64()), ("from the PC", Some(2)));
}

const GITHUB: &str = "otpauth://totp/GitHub:alexplays?secret=JBSWY3DPEHPK3PXP&issuer=GitHub";

#[test]
fn a_group_form_that_was_open_changes_only_what_was_changed_in_it() {
    let folder = Folder::new("group form");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let [a, b, c] = ["A", "B", "C"].map(|title| ask(&mut phone, "save", json!({"title": title, "password": "x"})));
    ask(&mut phone, "group", json!({"name": "Mine", "colour": 1, "put": [a, c]}));
    // The form is open with A and C in it. Meanwhile the PC puts B in and gives it another colour.
    ask(&mut phone, "member", json!({"key": b, "name": "Mine", "on": true}));
    ask(&mut phone, "group", json!({"was": "Mine", "colour": 6}));
    let inside = |phone: &mut Phone, name: &str| ask(phone, "rows", json!({"group": name})).as_array().unwrap().iter().map(|row| row["name"].as_str().unwrap().to_owned()).collect::<Vec<_>>();
    ask(&mut phone, "group", json!({"was": "Mine", "name": "Ours", "out": [c]}));
    assert_eq!(inside(&mut phone, "Ours"), ["A", "B"]);
    assert_eq!(ask(&mut phone, "groups", json!({}))[0]["colour"], 6);
    ask(&mut phone, "group", json!({"was": "Ours", "colour": 3, "put": [c]}));
    assert_eq!((ask(&mut phone, "groups", json!({}))[0]["name"].clone(), inside(&mut phone, "Ours").len()), (json!("Ours"), 3));
    for with in [json!({"was": "Ours", "name": " "}), json!({"put": [a]}), json!({"was": "Gone", "put": [a]})] {
        assert!(phone.call("group", &with, NOW * 1000).is_err(), "{with}");
    }
    // A code that was ticked, and got its login before that was saved.
    let code = ask(&mut phone, "save", json!({"title": "", "password": "", "code": GITHUB}));
    ask(&mut phone, "save", json!({"title": "GitHub", "username": "alexplays", "password": "x", "url": "github.com"}));
    ask(&mut phone, "group", json!({"was": "Ours", "put": [code]}));
    assert!(inside(&mut phone, "Ours").contains(&"GitHub".to_owned()));
}

#[test]
fn a_code_comes_back_only_where_nobody_has_it() {
    let folder = Folder::new("back");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let codes = |phone: &mut Phone| ask(phone, "rows", json!({"only": "codes"})).as_array().unwrap().len();
    let key = ask(&mut phone, "save", json!({"title": "", "password": "", "code": GITHUB}));
    ask(&mut phone, "remove", json!({"key": key}));
    // Another entry got the same key meanwhile.
    ask(&mut phone, "save", json!({"title": "Work", "username": "sam", "password": "x", "code": "JBSWY3DPEHPK3PXP"}));
    assert_eq!(phone.call("restore", &json!({"at": 0, "code": true}), NOW * 1000).unwrap_err(), "Work has this code already.");
    assert_eq!((codes(&mut phone), ask(&mut phone, "bin", json!({})).as_array().unwrap().len()), (1, 1));
    // Two in the bin, and the first one pressed twice.
    for title in ["One", "Two"] {
        let key = ask(&mut phone, "save", json!({"title": title, "password": "x"}));
        ask(&mut phone, "remove", json!({"key": key}));
    }
    let first = ask(&mut phone, "bin", json!({}))[0].clone();
    ask(&mut phone, "restore", first.clone());
    assert!(phone.call("restore", &first, NOW * 1000).unwrap_err().contains("any more"));
    assert_eq!(ask(&mut phone, "bin", json!({})).as_array().unwrap().iter().map(|one| one["name"].as_str().unwrap()).collect::<Vec<_>>(), ["One", "GitHub"]);
}

#[test]
fn how_many_wear_a_logo_of_ones_own() {
    let folder = Folder::new("worn");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let key = ask(&mut phone, "save", json!({"title": "Corner Bakery", "username": "alex", "password": "one", "code": "JBSWY3DPEHPK3PXP"}));
    ask(&mut phone, "save", json!({"title": "Else", "password": "two"}));
    let mut picture = std::io::Cursor::new(Vec::new());
    image::RgbaImage::from_pixel(60, 60, image::Rgba([224, 122, 47, 255])).write_to(&mut picture, image::ImageFormat::Png).unwrap();
    phone.add_logo(key.as_str().unwrap(), picture.get_ref(), NOW).unwrap();
    let own = ask(&mut phone, "logos", json!({}))["own"][0].clone();
    // A login and its code are one entry. One that goes by the name counts too.
    assert_eq!(ask(&mut phone, "worn", json!({"icon": own})), 1);
    ask(&mut phone, "save", json!({"title": "Corner Bakery", "username": "sam", "password": "three"}));
    assert_eq!(ask(&mut phone, "worn", json!({"icon": own})), 2);
    assert_eq!((ask(&mut phone, "worn", json!({"icon": 40_250})), ask(&mut phone, "worn", json!({}))), (json!(0), json!(0)));
}

#[test]
fn thousands_with_the_same_name_take_no_longer() {
    let folder = Folder::new("thousands");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let mut table = String::from("name,url,username,password\n");
    for i in 0..4000 {
        table += &format!("Shop,https://site{i}.example,alex,made up {i}\n");
    }
    phone.read_file("made up.csv", table.as_bytes(), None).unwrap();
    ask(&mut phone, "bring in", json!({}));
    let start = std::time::Instant::now();
    let rows = ask(&mut phone, "rows", json!({}));
    let took = start.elapsed();
    // Still told apart, by the site.
    assert!(rows.as_array().unwrap().iter().all(|row| row["apart"].as_str().unwrap().ends_with(".example")));
    assert!(took.as_millis() < 500, "{took:?}");
}

/// A new code for an entry that has one takes its place, as after setting two-factor up again on a site.
#[test]
fn a_new_code_takes_the_place_of_the_old_one() {
    let folder = Folder::new("newcode");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let ask = |phone: &mut Phone, what: &str, with: Value| phone.call(what, &with, NOW * 1000).unwrap_or_else(|e| panic!("{what}: {e}"));
    for password in ["", "secret"] {
        let title = format!("Corner {password}");
        let key = ask(&mut phone, "save", json!({"title": title, "username": "alex", "password": password, "code": if password.is_empty() { "NB2W45DFOIZA2345" } else { "NB2W45DFOIZA2346" }}));
        ask(&mut phone, "group", json!({"was": "", "name": title, "put": [key], "out": []}));
        let before = ask(&mut phone, "entry", json!({"key": key}));
        let new = if password.is_empty() { "GEZDGNBVGY3TQOJQ" } else { "GEZDGNBVGY3TQOJR" };
        let saved = ask(&mut phone, "save", json!({"key": key, "title": title, "username": "alex", "password": password, "code": format!("otpauth://totp/Other:sam?secret={new}&issuer=Other")}));
        let after = ask(&mut phone, "entry", json!({"key": saved}));
        assert_eq!((&after["name"], &after["user"]), (&before["name"], &before["user"]));
        assert_ne!(after["code"], before["code"]);
        let group = ask(&mut phone, "rows", json!({"search": "", "only": "", "group": title}));
        assert_eq!(group.as_array().unwrap().len(), 1);
    }
    assert_eq!(ask(&mut phone, "bin", json!({})).as_array().unwrap().len(), 2);
    // One that belongs to another entry stays there.
    let other = ask(&mut phone, "save", json!({"title": "Else", "username": "", "password": "x"}));
    let no = phone.call("save", &json!({"key": other, "title": "Else", "password": "x", "code": "GEZDGNBVGY3TQOJR"}), NOW * 1000).unwrap_err();
    assert_eq!(no, "Corner secret has this code already.");
}

#[test]
fn a_new_name_or_a_second_login_leaves_the_code_where_it_is() {
    let folder = Folder::new("rename");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let ask = |phone: &mut Phone, what: &str, with: Value| phone.call(what, &with, NOW * 1000).unwrap_or_else(|e| panic!("{what}: {e}"));
    let key = ask(&mut phone, "save", json!({"title": "GitLab", "username": "alexplays", "password": "x"}));
    ask(&mut phone, "add codes", json!({"text": "otpauth://totp/GitLab:alexplays?secret=NB2W45DFOIZA2345&issuer=GitLab"}));
    let has = |phone: &mut Phone| phone.call("entry", &json!({"key": key}), NOW * 1000).unwrap()["code"].is_string();
    assert!(has(&mut phone));
    ask(&mut phone, "save", json!({"title": "GitLab", "username": "sam", "password": "y"}));
    assert!(has(&mut phone));
    ask(&mut phone, "save", json!({"key": key, "title": "Work repo", "username": "al", "password": "x"}));
    assert!(has(&mut phone));
}

fn code_of(phone: &mut Phone, key: &Value) -> Value {
    ask(phone, "entry", json!({"key": key}))["code"].clone()
}

#[test]
fn a_new_code_never_makes_another_entry_vanish() {
    let folder = Folder::new("vanish");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let a = ask(&mut phone, "save", json!({"title": "Router", "username": "alex", "password": "", "code": "NB2W45DFOIZA2345"}));
    ask(&mut phone, "save", json!({"title": "Garage", "username": "sam", "password": "", "code": "GEZDGNBVGY3TQOJQ"}));
    // The key of the garage, put in at the router by mistake.
    let done = phone.call("save", &json!({"key": a, "title": "Router", "username": "alex", "password": "", "code": "GEZDGNBVGY3TQOJQ"}), NOW * 1000);
    let names: Vec<String> = ask(&mut phone, "rows", json!({})).as_array().unwrap().iter().map(|row| row["name"].as_str().unwrap().to_owned()).collect();
    assert!(names.contains(&"Garage".to_owned()) && names.contains(&"Router".to_owned()), "{names:?} {done:?}");
    assert_eq!(done.unwrap_err(), "Garage has this code already.");
}

#[test]
fn a_counter_goes_on_where_it_was_in_its_new_place() {
    let folder = Folder::new("counter");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let link = "otpauth://hotp/Door:alex?secret=GEZDGNBVGY3TQOJQ&issuer=Door&counter=0";
    let alone = ask(&mut phone, "save", json!({"title": "", "password": "", "code": link}));
    for _ in 0..5 {
        ask(&mut phone, "next", json!({"key": alone}));
    }
    let now = code_of(&mut phone, &alone);
    // It belongs to a login that has an old one.
    let login = ask(&mut phone, "save", json!({"title": "Office", "username": "x", "password": "y", "code": "NB2W45DFOIZA2345"}));
    ask(&mut phone, "save", json!({"key": login, "title": "Office", "username": "x", "password": "y", "code": link}));
    assert_eq!(code_of(&mut phone, &login), now);
}

#[test]
fn the_same_key_with_other_details_puts_them_right() {
    let folder = Folder::new("details");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    for password in ["", "y"] {
        let key = if password.is_empty() { "NB2W45DFOIZA2345" } else { "NB2W45DFOIZA2346" };
        let entry = ask(&mut phone, "save", json!({"title": format!("Office{password}"), "username": "x", "password": password, "code": key}));
        // The site's QR code says eight digits.
        ask(&mut phone, "save", json!({"key": entry, "title": format!("Office{password}"), "username": "x", "password": password, "code": format!("otpauth://totp/Office:x?secret={key}&issuer=Office&digits=8")}));
        assert_eq!(code_of(&mut phone, &entry).as_str().unwrap().len(), 8, "{password:?}");
        // The key alone says nothing about them, so they stay.
        ask(&mut phone, "save", json!({"key": entry, "title": format!("Office{password}"), "username": "x", "password": password, "code": key}));
        assert_eq!(code_of(&mut phone, &entry).as_str().unwrap().len(), 8, "{password:?}");
    }
}

#[test]
fn a_code_stays_through_a_new_name_after_its_first_login_went() {
    let folder = Folder::new("stale");
    let mut phone = Phone::new(&folder.0);
    phone.create("made up", NOW).unwrap();
    let first = ask(&mut phone, "save", json!({"title": "GitHub", "username": "alexplays", "password": "a", "code": "JBSWY3DPEHPK3PXP"}));
    ask(&mut phone, "remove", json!({"key": first}));
    let next = ask(&mut phone, "save", json!({"title": "GitHub", "username": "alexplays", "password": "b"}));
    assert!(code_of(&mut phone, &next).is_string());
    ask(&mut phone, "save", json!({"key": next, "title": "Work repo", "username": "al", "password": "b"}));
    assert!(code_of(&mut phone, &next).is_string(), "the code fell off");
}

#[test]
fn a_new_code_keeps_what_was_said_about_the_old_one() {
    let folder = Folder::new("kept apart");
    // Set apart on the PC from the login with its name, and used a lot.
    let mut contents = Contents::default();
    contents.accounts.push(Account::from_key("GitHub", "alexplays", "JBSWY3DPEHPK3PXP").unwrap());
    let old = contents.accounts[0].id();
    contents.links.insert(old.clone(), None);
    contents.uses.insert(old.clone(), 9);
    contents.uses.insert("a".into(), 3);
    let copy = vault_of("made up", vec![login("a", "GitHub", "alexplays", "p", "github.com")], contents);
    let mut phone = Phone::new(&folder.0);
    phone.take(&copy, "made up", NOW).unwrap();
    let new = ask(&mut phone, "save", json!({"key": old, "title": "GitHub", "username": "alexplays", "password": "", "code": "NB2W45DFOIZA2345"}));
    let rows = ask(&mut phone, "rows", json!({}));
    assert_eq!(rows.as_array().unwrap().len(), 2, "it went to the login");
    assert_eq!(rows[0]["key"], new, "it's not at the top any more");
}

#[test]
fn unlinked_and_linked_again_undoes_nothing() {
    let folder = Folder::new("relink");
    let (mut phone, mut pc, mut contents, mut open, letter, _) = linked(&folder);
    let mut file = phone.step(Some(&letter), NOW * 1000).unwrap().letter.unwrap_or(letter);
    let mut clock = (NOW + 10) * 1000;
    file = pc.step(Some(&file), &mut contents, &mut open, clock).unwrap().letter.unwrap_or(file);
    let of = |phone: &mut Phone| ask(phone, "rows", json!({"only": "passwords"})).as_array().unwrap().iter().map(|row| row["key"].as_str().unwrap().to_owned()).collect::<Vec<_>>();
    let first = of(&mut phone)[0].clone();
    let extra = ask(&mut phone, "save", json!({"title": "Only here", "password": "x"})).as_str().unwrap().to_owned();
    file = phone.step(Some(&file), clock + 1000).unwrap().letter.unwrap_or(file);
    file = pc.step(Some(&file), &mut contents, &mut open, clock + 2000).unwrap().letter.unwrap_or(file);
    ask(&mut phone, "unlink", json!({}));
    assert!(ask(&mut phone, "linked", json!({})).is_null() && phone.step(Some(&file), clock).is_err());
    // Apart, one is removed here and another added there. It's locked and opened in between.
    phone.call("remove", &json!({"key": extra}), clock + 60_000).unwrap();
    phone.lock();
    assert!(phone.unlock("made up").unwrap());
    assert!(ask(&mut phone, "linked", json!({})).is_null());
    open.logins.push(login("new", "There", "", "y", ""));
    clock += 100_000;
    file = pc.step(Some(&file), &mut contents, &mut open, clock).unwrap().letter.unwrap_or(file);
    assert!(phone.link(&pc.code(), "on the PC", "phone", &file).unwrap());
    for n in 1..4 {
        file = phone.step(Some(&file), clock + n * 2000).unwrap().letter.unwrap_or(file);
        file = pc.step(Some(&file), &mut contents, &mut open, clock + n * 2000 + 1000).unwrap().letter.unwrap_or(file);
    }
    let here = of(&mut phone);
    assert!(here.contains(&"new".to_owned()) && here.contains(&first) && !here.contains(&extra), "{here:?}");
    assert!(!open.logins.iter().any(|l| l.id == extra) && open.removed.iter().any(|l| l.id == extra));
    assert!(phone.step(Some(&file), clock + 20_000).unwrap().letter.is_none());
}
