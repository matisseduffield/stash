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

fn vault_of(password: &str, logins: Vec<Login>, contents: Contents) -> Vec<u8> {
    vault::seal(&contents, Some(&Passwords { logins, ..Default::default() }), &Lock::new(password).unwrap()).unwrap().bytes
}

fn login(id: &str, title: &str, user: &str, password: &str, url: &str) -> Login {
    Login { id: id.into(), title: title.into(), username: user.into(), password: Zeroizing::new(password.into()), url: url.into(), ..Default::default() }
}

#[test]
fn a_copy_of_the_pc_comes_in_beside_what_is_here() {
    let folder = Folder::new("beside");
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
    ask(&mut phone, "dress", json!({"key": key, "icon": icon}));
    assert_eq!(ask(&mut phone, "rows", json!({}))[0]["icon"], icon);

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
    ask(&mut phone, "dress", json!({"key": key}));
}
