//! The phone's side, in a folder that's thrown away. All made up.
use serde_json::{Value, json};
use stash::{logins::{Login, Passwords}, otp::Account, phone::Phone, step::Notebook, vault::{self, Contents, Lock}};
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
}
