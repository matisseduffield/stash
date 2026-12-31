//! The daily copy, in a folder that's thrown away. All made up.
use base64::{Engine, engine::general_purpose::STANDARD};
use serde_json::{Value, json};
use stash::{phone::Phone, vault};
use std::{fs, path::PathBuf};

const NOW: u64 = 1_800_000_000;

struct Folder(PathBuf);
impl Folder {
    fn new(name: &str) -> Self {
        let path = std::env::temp_dir().join(format!("stash-daily-{name}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&path);
        Self(path)
    }
}
impl Drop for Folder {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

fn made(folder: &Folder, password: &str) -> Phone {
    let mut phone = Phone::new(&folder.0);
    phone.create(password, NOW).unwrap();
    phone.call("save", &json!({"title": "GitHub", "username": "alex@example.com", "password": "very secret", "url": "github.com"}), NOW * 1000).unwrap();
    phone
}

fn start(bytes: &[u8]) -> String {
    STANDARD.encode(&bytes[..bytes.len().min(24)])
}

fn whose(phone: &mut Phone, bytes: &[u8]) -> String {
    phone.call("whose", &json!({"start": start(bytes)}), 0).unwrap().as_str().unwrap().to_owned()
}

fn copies(phone: &mut Phone, day: &str, files: &[(String, &[u8])]) -> Value {
    let files: Vec<Value> = files.iter().map(|(name, bytes)| json!({"name": name, "start": start(bytes)})).collect();
    phone.call("copies", &json!({"day": day, "files": files}), 0).unwrap()
}

#[test]
fn a_locked_store_can_be_copied_and_opens_only_with_its_password() {
    let folder = Folder::new("locked");
    let mut phone = made(&folder, "made up");
    phone.lock();
    let copy = phone.sealed().unwrap().unwrap();
    assert_eq!(copy, fs::read(vault::file(&folder.0)).unwrap());
    assert!(!copy.windows(4).any(|part| part == b"alex" || part == b"GitH" || part == b"secr"));
    assert!(vault::open(&copy, "Made up").is_err());
    let (_, passwords, _) = vault::open(&copy, "made up").unwrap();
    assert_eq!(passwords.logins[0].password.as_str(), "very secret");
    // Asking for one opened nothing.
    assert_eq!(phone.state(), "locked");
    assert!(phone.call("rows", &json!({}), 0).is_err() && phone.keys().is_err());
}

#[test]
fn a_damaged_store_is_never_copied() {
    let folder = Folder::new("damaged");
    let mut phone = made(&folder, "made up");
    let (file, good) = (vault::file(&folder.0), phone.sealed().unwrap().unwrap());
    phone.lock();
    let mut wrong = good.clone();
    let middle = wrong.len() / 2;
    wrong[middle] ^= 1;
    // One bit, half of it, nothing in it, zeros, or no file at all.
    for bad in [Some(wrong), Some(good[..middle].to_vec()), Some(Vec::new()), Some(vec![0; good.len()]), None] {
        match bad {
            Some(bytes) => fs::write(&file, bytes).unwrap(),
            None => fs::remove_file(&file).unwrap(),
        }
        assert!(phone.sealed().unwrap().is_none());
    }
    // Without the copy of the last save nobody can tell, so it waits until Stash is open. Then it's made from what's open.
    fs::write(&file, &good).unwrap();
    fs::remove_file(vault::backups(&folder.0).join("vault latest.dat")).unwrap();
    assert!(phone.sealed().unwrap().is_none());
    assert!(phone.unlock("made up").unwrap());
    assert!(vault::open(&phone.sealed().unwrap().unwrap(), "made up").is_ok());
}

#[test]
fn whose_a_file_is() {
    let (one, two) = (Folder::new("one"), Folder::new("two"));
    let (mut phone, other) = (made(&one, "made up"), made(&two, "made up"));
    let (mine, theirs) = (phone.sealed().unwrap().unwrap(), other.sealed().unwrap().unwrap());
    phone.change_password("made up", "newer one", NOW + 5).unwrap();
    phone.lock();
    let now = phone.sealed().unwrap().unwrap();
    assert!(vault::open(&now, "newer one").is_ok() && vault::open(&now, "made up").is_err());
    // From before the new master password it's still this one's.
    for (bytes, is) in [(&now[..], "ours"), (&mine, "ours"), (&mine[..30], "ours"), (&theirs, "theirs"), (b"", "empty"), (b"a shopping list, nothing of ours", "other"), (&mine[..20], "other")] {
        assert_eq!(whose(&mut phone, bytes), is);
    }
    assert_eq!(phone.call("whose", &json!({"start": null}), 0).unwrap(), "unknown");
}

#[test]
fn a_folder_keeps_the_newest_and_whatever_is_not_from_here() {
    let (one, two) = (Folder::new("keeps"), Folder::new("theirs"));
    let (mut phone, other) = (made(&one, "made up"), made(&two, "made up"));
    let (mine, theirs) = (phone.sealed().unwrap().unwrap(), other.sealed().unwrap().unwrap());
    phone.lock();
    let today = "2027-01-20";
    assert_eq!(copies(&mut phone, today, &[]), json!({"name": "Stash copy 2027-01-20.vault", "today": [], "old": []}));
    let mut files: Vec<(String, &[u8])> = (1..=19).map(|day| (format!("Stash copy 2027-01-{day:02}.vault"), &mine[..])).collect();
    // 13 from before stay, with today's that's 14. The oldest six go, the oldest last.
    assert_eq!(copies(&mut phone, today, &files), json!({"name": "Stash copy 2027-01-20.vault", "today": [], "old": [5, 4, 3, 2, 1, 0]}));
    for (name, bytes) in [
        ("Stash copy 2026-01-01.vault", &theirs[..]),
        ("Stash copy 2026-01-02.vault", b""),
        ("Stash copy 2026-01-03.vault", b"something else altogether, and long"),
        ("Stash copy 2030-01-01.vault", &mine),
        ("Stash backup 2026-01-01.vault", &mine),
        ("Stash copy 2026-1-1.vault", &mine),
        ("Stash copy 2026-01-04 (a).vault", &mine),
        ("Holiday.jpg", b"not ours at all, whatever it is"),
    ] {
        files.push((name.into(), bytes));
    }
    assert_eq!(copies(&mut phone, today, &files)["old"], json!([5, 4, 3, 2, 1, 0]));
    // One from today already, and another PC's. They keep their names, and only ours makes way.
    files.push(("Stash copy 2027-01-20.vault".into(), &theirs));
    files.push(("Stash copy 2027-01-20 (2).vault".into(), &mine));
    let plan = copies(&mut phone, today, &files);
    assert_eq!((&plan["name"], &plan["today"]), (&json!("Stash copy 2027-01-20 (3).vault"), &json!([28])));
    // One that can't be read right now may be anyone's.
    let plan = phone.call("copies", &json!({"day": today, "files": [{"name": "Stash copy 2027-01-20.vault", "start": null}]}), 0).unwrap();
    assert_eq!(plan, json!({"name": "Stash copy 2027-01-20 (2).vault", "today": [], "old": []}));
}
