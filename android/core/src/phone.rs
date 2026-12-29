//! What the Android app asks for. Everything that's secret lives here: the app gets what it shows, and nothing of it before
//! the store is open. Questions and answers are JSON, except for the master password and the keys, which are plain bytes
//! that the app wipes.

use crate::{
    icons, logins::{Login, Passwords, REMOVED}, make, otp::{self, Account, Kind}, own, qr, rows::{self, Row}, site,
    step::{self, Notebook}, strength,
    vault::{self, Contents, Key, Lock, OpenError},
};
use serde::Deserialize;
use serde_json::{Value, json};
use std::{cell::Cell, collections::BTreeMap, fs, path::{Path, PathBuf}, sync::Mutex};
use zeroize::Zeroizing;

mod extra;

/// What's kept with a key for something beside the store. See `Lock::key_for`.
const APPS: &[u8] = b"apps";

pub struct Phone {
    folder: PathBuf,
    open: Option<Open>,
    coming: Option<extra::Coming>,
    /// Counts up whenever the logos of someone's own may have changed.
    logos: u64,
}

struct Open {
    contents: Contents,
    passwords: Passwords,
    lock: Lock,
    book: Option<Notebook>,
    rows: Vec<Row>,
    /// Which login someone picked for an app: by its name and who signed it, so another app can't pass for it.
    apps: BTreeMap<String, String>,
}

type Answer = Result<Value, String>;

#[derive(Deserialize)]
struct Entry {
    #[serde(default)]
    key: String,
    title: String,
    #[serde(default)]
    username: String,
    password: Zeroizing<String>,
    #[serde(default)]
    url: String,
    #[serde(default)]
    notes: Zeroizing<String>,
    /// A key or a link for a code, if one was put in.
    #[serde(default)]
    code: Zeroizing<String>,
}

const CLOSED: &str = "Stash is locked.";

impl Phone {
    pub fn new(folder: &Path) -> Self {
        Self { folder: folder.to_owned(), open: None, coming: None, logos: 0 }
    }

    /// "new", "locked", "open", or "missing" if there are only copies.
    pub fn state(&self) -> &'static str {
        match (&self.open, vault::file(&self.folder).try_exists().unwrap_or(true)) {
            (Some(_), _) => "open",
            (None, true) => "locked",
            (None, false) if vault::spares(&self.folder).is_empty() => "new",
            (None, false) => "missing",
        }
    }

    fn book_file(&self) -> PathBuf {
        self.folder.join("step.dat")
    }

    fn apps_file(&self) -> PathBuf {
        self.folder.join("apps.dat")
    }

    fn opened(&mut self, contents: Contents, passwords: Passwords, lock: Lock) {
        let book = lock.key_for(step::FOR).and_then(|key| Notebook::open(&key, &fs::read(self.book_file()).ok()?).ok());
        let apps = lock.key_for(APPS).and_then(|key| step::open_beside(&key, &fs::read(self.apps_file()).ok()?).ok()).unwrap_or_default();
        self.open = Some(Open { contents, passwords, lock, book, rows: Vec::new(), apps });
        self.logos += 1;
        self.arrange();
    }

    /// Puts someone's own logos where the thread that asks can find them.
    fn shelve(&self) {
        thread_local! { static SEEN: Cell<u64> = const { Cell::new(u64::MAX) } }
        if SEEN.replace(self.logos) != self.logos {
            icons::put(self.open.as_ref().map(|open| own::all(&open.contents, Some(&open.passwords))).unwrap_or_default());
        }
    }

    fn arrange(&mut self) {
        self.shelve();
        if let Some(open) = &mut self.open {
            open.rows = rows::build(&open.passwords.logins, &open.contents.accounts, &open.contents.links, &open.contents.uses);
        }
    }

    pub fn create(&mut self, password: &str, now: u64) -> Result<(), String> {
        if self.state() != "new" {
            return Err("There's a Stash here already.".into());
        }
        if password.is_empty() {
            return Err("Choose a master password first.".into());
        }
        let (mut contents, passwords, mut lock) = (Contents::default(), Passwords::default(), Lock::new(password)?);
        vault::save(&self.folder, &mut contents, Some(&passwords), &mut lock, now)?;
        self.opened(contents, passwords, lock);
        Ok(())
    }

    /// Starts with a copy of the store from the PC.
    pub fn take(&mut self, copy: &[u8], password: &str, now: u64) -> Result<(), String> {
        if self.state() == "locked" || self.state() == "open" {
            return Err("There's a Stash here already.".into());
        }
        if !vault::is_vault(copy) {
            return Err("That isn't a copy of Stash.".into());
        }
        let (mut contents, passwords, mut lock) = vault::open(copy, password).map_err(|e| e.to_string())?;
        // It's this phone's own from here on, so it gets a lock of its own.
        vault::put_back(&self.folder, copy, now)?;
        lock = Lock::new(password)?.replacing(&lock);
        vault::save(&self.folder, &mut contents, Some(&passwords), &mut lock, now)?;
        self.opened(contents, passwords, lock);
        Ok(())
    }

    /// False if the password isn't right.
    pub fn unlock(&mut self, password: &str) -> Result<bool, String> {
        self.with_file(|bytes| vault::open(bytes, password))
    }

    /// With the keys the phone's hardware kept.
    pub fn unlock_keys(&mut self, keys: &[u8]) -> Result<bool, String> {
        let (codes, rest) = keys.split_first_chunk::<32>().ok_or("Those aren't the keys.")?;
        let passwords: &[u8; 32] = rest.try_into().map_err(|_| "Those aren't the keys.")?;
        self.with_file(|bytes| vault::open_with(bytes, Key::new(*codes), Key::new(*passwords)))
    }

    fn with_file(&mut self, open: impl Fn(&[u8]) -> Result<(Contents, Passwords, Lock), OpenError>) -> Result<bool, String> {
        let bytes = vault::read(&vault::file(&self.folder)).map_err(|e| e.to_string())?;
        match open(&bytes) {
            Ok((contents, passwords, lock)) => self.opened(contents, passwords, lock),
            Err(OpenError::WrongPassword) => return Ok(false),
            Err(why) => return Err(why.to_string()),
        }
        Ok(true)
    }

    pub fn keys(&self) -> Result<Zeroizing<Vec<u8>>, String> {
        let (codes, passwords) = self.open()?.lock.keys().ok_or(CLOSED)?;
        Ok(Zeroizing::new([&codes[..], &passwords[..]].concat()))
    }

    /// Everything that was open is dropped, and wiped with that.
    pub fn lock(&mut self) {
        self.open = None;
        self.coming = None;
        self.logos += 1;
        self.shelve();
    }

    pub fn change_password(&mut self, old: &str, new: &str, now: u64) -> Result<bool, String> {
        if new.is_empty() {
            return Err("Choose a new master password first.".into());
        }
        let bytes = vault::read(&vault::file(&self.folder)).map_err(|e| e.to_string())?;
        match vault::open(&bytes, old) {
            Err(OpenError::WrongPassword) => return Ok(false),
            Err(why) => return Err(why.to_string()),
            Ok(_) => {}
        }
        let (folder, book, apps) = (self.folder.clone(), self.book_file(), self.apps_file());
        let open = self.open.as_mut().ok_or(CLOSED)?;
        let mut lock = Lock::new(new)?.replacing(&open.lock);
        vault::save(&folder, &mut open.contents, Some(&open.passwords), &mut lock, now)?;
        open.lock = lock;
        open.write_book(&book)?;
        open.write_apps(&apps)?;
        Ok(true)
    }

    fn open(&self) -> Result<&Open, String> {
        self.open.as_ref().ok_or_else(|| CLOSED.into())
    }

    /// Changes the store and saves it. If it can't be saved, nothing was changed.
    fn edit<T>(&mut self, now: u64, change: impl FnOnce(&mut Contents, &mut Passwords) -> Result<T, String>) -> Result<T, String> {
        let (folder, file) = (self.folder.clone(), self.book_file());
        let open = self.open.as_mut().ok_or(CLOSED)?;
        let (mut contents, mut passwords) = (open.contents.clone(), open.passwords.clone());
        let out = change(&mut contents, &mut passwords)?;
        own::sort(&mut contents, &mut passwords);
        vault::save(&folder, &mut contents, Some(&passwords), &mut open.lock, now)?;
        (open.contents, open.passwords) = (contents, passwords);
        // Written down right away, as by the next look something may be thrown out too. If that fails it's found then.
        if let Some(book) = &mut open.book
            && book.note(&open.contents, &open.passwords, now * 1000)?
        {
            let _ = open.write_book(&file);
        }
        self.logos += 1;
        self.arrange();
        Ok(out)
    }

    /// Links this phone with the PC: what its code said, its master password, and the letter it left. False if the password isn't the PC's.
    pub fn link(&mut self, code: &str, password: &str, name: &str, letter: &[u8]) -> Result<bool, String> {
        let file = self.book_file();
        let open = self.open.as_mut().ok_or(CLOSED)?;
        // What it knows stays known if it was linked before, so what was removed on the PC meanwhile doesn't come back.
        let mut book = match &open.book {
            Some(before) => before.relinked(code, password)?,
            None => Notebook::linked(code, password)?,
        };
        if !book.reads(letter).map_err(|e| e.to_string())? {
            return Ok(false);
        }
        // A phone's own folder never goes anywhere else.
        book.settle("phone", name, "phone", 0)?;
        open.book = Some(book);
        open.write_book(&file)?;
        Ok(true)
    }

    /// Joins this phone with the letter its other device left, and gives back what's to be written over it.
    pub fn step(&mut self, letter: Option<&[u8]>, clock: u64) -> Result<step::Step, String> {
        let (folder, file) = (self.folder.clone(), self.book_file());
        let open = self.open.as_mut().ok_or(CLOSED)?;
        let mut book = open.book.clone().ok_or("This phone isn't linked to your PC.")?;
        let (mut contents, mut passwords) = (open.contents.clone(), open.passwords.clone());
        let step = book.step(letter, &mut contents, &mut passwords, clock).map_err(|e| e.to_string())?;
        if step.changed {
            vault::save(&folder, &mut contents, Some(&passwords), &mut open.lock, clock / 1000)?;
            (open.contents, open.passwords) = (contents, passwords);
        }
        open.book = Some(book);
        open.write_book(&file)?;
        self.logos += 1;
        self.arrange();
        Ok(step)
    }

    fn unique(&self, key: &str) -> Result<&Row, String> {
        self.open()?.rows.iter().find(|row| row.key() == key).ok_or_else(|| "That isn't here any more.".into())
    }

    pub fn password(&self, key: &str) -> Result<Zeroizing<String>, String> {
        let login = self.unique(key)?.login.ok_or("There's no password for this.")?;
        Ok(self.open()?.passwords.logins[login].password.clone())
    }

    pub fn call(&mut self, what: &str, ask: &Value, clock: u64) -> Answer {
        let now = clock / 1000;
        let text = |name: &str| ask[name].as_str().unwrap_or_default().to_owned();
        self.shelve();
        match what {
            "state" => Ok(json!(self.state())),
            "rows" => {
                let open = self.open()?;
                let only = text("only");
                let found = rows::search(&open.rows, &text("search"));
                let group = Some(text("group")).filter(|name| !name.is_empty()).and_then(|name| open.contents.groups.iter().find(|group| group.name == name));
                let fits = |row: &&&Row| match only.as_str() {
                    "codes" => row.code.is_some(),
                    "passwords" => row.login.is_some(),
                    _ => true,
                };
                Ok(found.iter().filter(fits).filter(|row| group.is_none_or(|group| group.has(row))).map(|row| open.shown(row, now)).collect())
            }
            "entry" => {
                let row = self.unique(&text("key"))?;
                let open = self.open()?;
                let mut out = open.shown(row, now);
                if let Some(at) = row.login {
                    let login = &open.passwords.logins[at];
                    out["title"] = json!(login.title);
                    out["username"] = json!(login.username);
                    out["url"] = json!(login.url);
                    out["site"] = json!(site::short(&login.url));
                    out["page"] = json!(site::page(&login.url));
                    out["notes"] = json!(login.notes.as_str());
                    out["strength"] = json!(strength::of(&login.password, &[&login.title, &login.username]) as u8);
                    out["again"] = json!(open.passwords.logins.iter().filter(|other| other.password == login.password && !login.password.is_empty()).count() - usize::from(!login.password.is_empty()));
                    out["earlier"] = json!(login.earlier.len());
                    out["changed"] = json!(login.changed);
                }
                if let (None, Some(at)) = (row.login, row.code) {
                    let account = &open.contents.accounts[at];
                    out["title"] = json!(account.title());
                    out["username"] = json!(account.subtitle());
                }
                out["groups"] = open.contents.groups.iter().filter(|group| group.has(row)).map(|group| json!({"name": group.name, "colour": group.rgb()})).collect();
                Ok(out)
            }
            "used" => {
                let ids = self.unique(&text("key"))?.ids.clone();
                self.edit(now, |contents, _| {
                    for id in ids {
                        *contents.uses.entry(id).or_default() += 1;
                    }
                    Ok(Value::Null)
                })
            }
            // Only for codes that change with every use: this one is used up.
            "next" => {
                let at = self.unique(&text("key"))?.code.ok_or("There's no code for this.")?;
                self.edit(now, |contents, _| {
                    if let Kind::Counter { next } = &mut contents.accounts[at].kind {
                        *next += 1;
                    }
                    Ok(Value::Null)
                })
            }
            "save" => {
                let entry: Entry = serde_json::from_value(ask.clone()).map_err(|e| e.to_string())?;
                self.save(entry, now)
            }
            "remove" => {
                let row = self.unique(&text("key"))?;
                let (login, code) = (row.login, row.code.filter(|_| row.login.is_none()));
                self.edit(now, |contents, passwords| {
                    if let Some(at) = login {
                        let gone = passwords.logins.remove(at);
                        passwords.removed.insert(0, gone);
                        passwords.removed.truncate(REMOVED);
                    }
                    if let Some(at) = code {
                        let gone = contents.accounts.remove(at);
                        contents.removed.insert(0, gone);
                        contents.removed.truncate(REMOVED);
                    }
                    Ok(Value::Null)
                })
            }
            "bin" => {
                let open = self.open()?;
                let login = |(at, login): (usize, &Login)| json!({"at": at, "code": false, "name": login.title, "user": login.username, "icon": rows::login_icon(login, &login.title)});
                let code = |(at, code): (usize, &Account)| json!({"at": at, "code": true, "name": code.title(), "user": code.subtitle(), "icon": rows::code_icon(code, code.title())});
                Ok(open.passwords.removed.iter().enumerate().map(login).chain(open.contents.removed.iter().enumerate().map(code)).collect())
            }
            "restore" => {
                let (at, code) = (ask["at"].as_u64().unwrap_or(u64::MAX) as usize, ask["code"] == true);
                self.edit(now, |contents, passwords| {
                    let gone = "That isn't here any more.";
                    if code {
                        let back = (at < contents.removed.len()).then(|| contents.removed.remove(at)).ok_or(gone)?;
                        contents.accounts.push(back);
                    } else {
                        let back = (at < passwords.removed.len()).then(|| passwords.removed.remove(at)).ok_or(gone)?;
                        passwords.logins.push(back);
                    }
                    Ok(Value::Null)
                })
            }
            "make" => {
                let length = ask["length"].as_u64().unwrap_or(20) as usize;
                Ok(json!(make::password_of(length.clamp(make::SHORTEST, make::LONGEST), ask["symbols"] != false, false)?.as_str()))
            }
            // What a scanned or pasted text is: a code to add, or the PC to link with.
            "read" => {
                let found = text("text");
                if Notebook::is_code(&found) {
                    return Ok(json!({"kind": "link"}));
                }
                let import = otp::import_text(&found)?;
                Ok(json!({"kind": "codes", "names": import.accounts.iter().map(|a| json!({"name": a.title(), "user": a.subtitle(), "icon": rows::code_icon(a, a.title())})).collect::<Vec<_>>(), "parts": import.parts}))
            }
            "add codes" => {
                let import = otp::import_text(&text("text"))?;
                self.edit(now, |contents, _| {
                    let before = contents.accounts.len();
                    for account in import.accounts {
                        if !contents.accounts.iter().any(|have| have.id() == account.id()) {
                            contents.accounts.push(account);
                        }
                    }
                    Ok(json!(contents.accounts.len() - before))
                })
            }
            "linked" => Ok(json!(self.open()?.book.as_ref().map(|book| book.heard))),
            "unlink" => {
                let file = self.book_file();
                self.open.as_mut().ok_or(CLOSED)?.book = None;
                match fs::remove_file(file) {
                    Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(format!("That couldn't be undone: {e}")),
                    _ => Ok(Value::Null),
                }
            }
            "fits" => {
                let open = self.open()?;
                let app = text("app");
                Ok(open.fits(&text("host"), &app).into_iter().map(|row| open.shown(row, now)).collect())
            }
            "remember app" => {
                let login = self.unique(&text("key"))?.ids[0].clone();
                let file = self.apps_file();
                let open = self.open.as_mut().ok_or(CLOSED)?;
                open.apps.insert(text("app"), login);
                open.write_apps(&file)?;
                Ok(Value::Null)
            }
            "counts" => {
                let open = self.open()?;
                Ok(json!({"passwords": open.passwords.logins.len(), "codes": open.contents.accounts.len(), "bin": open.passwords.removed.len() + open.contents.removed.len()}))
            }
            _ => self.more(what, ask, now),
        }
    }

    fn save(&mut self, entry: Entry, now: u64) -> Answer {
        if entry.title.trim().is_empty() && entry.url.trim().is_empty() {
            return Err("It needs a name.".into());
        }
        let code = if entry.code.trim().is_empty() {
            None
        } else if let Ok(mut import) = otp::import_text(&entry.code) {
            Some(import.accounts.remove(0))
        } else {
            Some(Account::typed(&entry.title, &entry.username, &entry.code)?)
        };
        let known = if entry.key.is_empty() { None } else { Some(self.unique(&entry.key)?.clone()) };
        let new = Login::new_id()?;
        let id = self.edit(now, |contents, passwords| {
            // A new code by itself.
            if let (None, Some(code)) = (&known, &code) && entry.password.is_empty() && entry.url.trim().is_empty() && entry.notes.trim().is_empty() {
                if contents.accounts.iter().any(|have| have.id() == code.id()) {
                    return Err("That's in here already.".into());
                }
                contents.accounts.push(code.clone());
                return Ok(code.id());
            }
            let at = match known.as_ref().map(|row| (row.login, row.code)) {
                Some((Some(at), _)) => at,
                // A code by itself: its name can change, and it gets a login once there's a password for it.
                Some((None, Some(at))) if entry.password.is_empty() => {
                    let account = &mut contents.accounts[at];
                    (account.issuer, account.name) = (entry.title.trim().to_owned(), entry.username.trim().to_owned());
                    return Ok(account.id());
                }
                other => {
                    if let Some((_, Some(at))) = other {
                        contents.links.insert(contents.accounts[at].id(), Some(new.clone()));
                    }
                    passwords.logins.push(Login { id: new.clone(), ..Default::default() });
                    passwords.logins.len() - 1
                }
            };
            let login = &mut passwords.logins[at];
            login.title = entry.title.trim().to_owned();
            login.username = entry.username.trim().to_owned();
            login.url = entry.url.trim().to_owned();
            login.notes = entry.notes.clone();
            login.set_password(entry.password.clone(), now);
            if let Some(code) = code {
                contents.links.insert(code.id(), Some(login.id.clone()));
                if !contents.accounts.iter().any(|have| have.id() == code.id()) {
                    contents.accounts.push(code);
                }
            }
            Ok(login.id.clone())
        })?;
        Ok(json!(id))
    }
}

impl Open {
    fn write_book(&self, file: &Path) -> Result<(), String> {
        let (Some(book), Some(key)) = (&self.book, self.lock.key_for(step::FOR)) else { return Ok(()) };
        vault::write(file, &book.seal(&key).map_err(|e| e.to_string())?)
    }

    fn write_apps(&self, file: &Path) -> Result<(), String> {
        let Some(key) = self.lock.key_for(APPS).filter(|_| !self.apps.is_empty()) else { return Ok(()) };
        vault::write(file, &step::seal_beside(&key, &self.apps).map_err(|e| e.to_string())?)
    }

    fn shown(&self, row: &Row, now: u64) -> Value {
        let mut out = json!({"key": row.key(), "name": row.name, "user": row.shown, "icon": row.icon, "login": row.login.is_some()});
        if let Some(account) = row.code.map(|at| &self.contents.accounts[at]) {
            out["code"] = json!(account.code_at(now));
            out["period"] = json!(match account.kind {
                Kind::Time { period } => period.max(1),
                Kind::Steam => 30,
                Kind::Counter { .. } => 0,
            });
        }
        out
    }

    /// What may be offered for a page or an app. For a page that's by its address alone, so a page that only looks like
    /// another gets nothing. An app can call itself anything, so it only gets what was picked for it before.
    fn fits(&self, host: &str, app: &str) -> Vec<&Row> {
        let host = rows::whole_host(host);
        let mine = |row: &&Row| row.login.is_some_and(|at| same_owner(&rows::whole_host(&self.passwords.logins[at].url), &host));
        if !host.is_empty() {
            let mut found: Vec<&Row> = self.rows.iter().filter(mine).collect();
            found.sort_by_key(|row| row.login.is_none_or(|at| rows::whole_host(&self.passwords.logins[at].url) != host));
            return found;
        }
        self.apps.get(app).into_iter().flat_map(|id| self.rows.iter().filter(move |row| row.ids[0] == *id)).collect()
    }
}

/// Endings under which anyone can have a name of their own, besides those with one part. Not all there are: with one that's
/// missing here, more is offered than should be, so the ones with pages of strangers matter most.
const SHARED: &[&str] = &[
    "github.io", "gitlab.io", "vercel.app", "netlify.app", "pages.dev", "workers.dev", "web.app", "firebaseapp.com", "herokuapp.com", "azurewebsites.net", "cloudfront.net",
    "amazonaws.com", "blogspot.com", "wordpress.com", "weebly.com", "wixsite.com", "squarespace.com", "myshopify.com", "tumblr.com", "replit.app", "repl.co", "glitch.me",
    "notion.site", "ngrok.io", "ngrok.app", "ngrok-free.app", "duckdns.org", "ddns.net", "no-ip.org", "dyndns.org", "surge.sh", "render.com", "onrender.com", "fly.dev", "deno.dev",
    "r2.dev", "webflow.io", "framer.app", "carrd.co", "itch.io", "neocities.org", "altervista.org", "translate.goog", "appspot.com", "run.app", "azurestaticapps.net", "ts.net",
    "trycloudflare.com", "sharepoint.com", "zendesk.com", "atlassian.net", "lovable.app", "bolt.host", "claude.site",
];

/// The part of an address that belongs to one owner: "login.nab.com.au" is nab.com.au's. None for a number or a bare name.
fn owner(host: &str) -> Option<&str> {
    let host = host.trim_end_matches('.');
    let labels: Vec<&str> = host.split('.').collect();
    if labels.len() < 2 || labels.iter().any(|label| label.is_empty()) || labels[labels.len() - 1].bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let shared = SHARED.iter().find(|end| host == **end || host.strip_suffix(**end).is_some_and(|rest| rest.ends_with('.')));
    let ending = match shared {
        Some(end) => end.split('.').count(),
        // Under a country, a short second part is usually everyone's: com.au, co.uk, or.jp.
        None if labels.len() > 2 && labels[labels.len() - 1].len() == 2 && labels[labels.len() - 2].len() <= 4 && EVERYONE.contains(&labels[labels.len() - 2]) => 2,
        None => 1,
    };
    // Without a name before the ending it's nobody's.
    let at = labels.len().checked_sub(ending + 1)?;
    Some(&host[labels[..at].iter().map(|label| label.len() + 1).sum()..])
}

const EVERYONE: &[&str] = &["com", "co", "net", "org", "gov", "govt", "gob", "gouv", "edu", "ac", "or", "ne", "go", "id", "asn", "sch", "nhs", "ltd", "plc", "me", "info", "biz", "web", "gen", "nom", "mil"];

fn same_owner(saved: &str, there: &str) -> bool {
    saved == there && !saved.is_empty() || matches!((owner(saved), owner(there)), (Some(a), Some(b)) if a == b)
}

// ---------------------------------------------------------------- the way in from Java

static PHONE: Mutex<Option<Phone>> = Mutex::new(None);

mod java {
    use super::*;
    use jni::{JNIEnv, objects::{JByteArray, JClass, JString}, sys::{jboolean, jbyteArray, jint, jlong}};
    use std::panic::{AssertUnwindSafe, catch_unwind};

    /// Runs something, and turns whatever goes wrong into an exception on the other side.
    fn run<T>(env: &mut JNIEnv, nothing: T, work: impl FnOnce(&mut JNIEnv, &mut Phone) -> Result<T, String>) -> T {
        let done = catch_unwind(AssertUnwindSafe(|| {
            let mut phone = PHONE.lock().unwrap_or_else(|broken| broken.into_inner());
            work(env, phone.as_mut().ok_or("Stash hasn't started.")?)
        }));
        let why = match done {
            Ok(Ok(out)) => return out,
            Ok(Err(why)) => why,
            Err(_) => "Something went wrong in Stash.".into(),
        };
        let _ = env.throw_new("java/lang/IllegalStateException", why);
        nothing
    }

    fn bytes(env: &mut JNIEnv, from: &JByteArray) -> Result<Zeroizing<Vec<u8>>, String> {
        env.convert_byte_array(from).map(Zeroizing::new).map_err(|e| e.to_string())
    }

    fn words(env: &mut JNIEnv, from: &JByteArray) -> Result<Zeroizing<String>, String> {
        String::from_utf8(bytes(env, from)?.to_vec()).map(Zeroizing::new).map_err(|_| "That isn't text.".into())
    }

    fn give(env: &mut JNIEnv, bytes: &[u8]) -> Result<jbyteArray, String> {
        env.byte_array_from_slice(bytes).map(|out| out.into_raw()).map_err(|e| e.to_string())
    }

    const NONE: jbyteArray = std::ptr::null_mut();

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_start(mut env: JNIEnv, _: JClass, folder: JString) {
        let Ok(folder) = env.get_string(&folder) else { return };
        let folder = PathBuf::from(String::from(folder));
        let mut phone = PHONE.lock().unwrap_or_else(|broken| broken.into_inner());
        if phone.as_ref().is_none_or(|phone| phone.folder != folder) {
            *phone = Some(Phone::new(&folder));
        }
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_call0(mut env: JNIEnv, _: JClass, what: JString, ask: JByteArray, clock: jlong) -> jbyteArray {
        run(&mut env, NONE, |env, phone| {
            let what: String = env.get_string(&what).map_err(|e| e.to_string())?.into();
            let ask = serde_json::from_slice(&bytes(env, &ask)?).map_err(|e| e.to_string())?;
            let answer = phone.call(&what, &ask, clock as u64)?;
            give(env, &Zeroizing::new(serde_json::to_vec(&answer).map_err(|e| e.to_string())?))
        })
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_create(mut env: JNIEnv, _: JClass, password: JByteArray, clock: jlong) {
        run(&mut env, (), |env, phone| phone.create(&words(env, &password)?, clock as u64 / 1000));
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_take(mut env: JNIEnv, _: JClass, copy: JByteArray, password: JByteArray, clock: jlong) {
        run(&mut env, (), |env, phone| {
            let copy = bytes(env, &copy)?;
            phone.take(&copy, &words(env, &password)?, clock as u64 / 1000)
        });
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_unlock(mut env: JNIEnv, _: JClass, password: JByteArray) -> jboolean {
        run(&mut env, 0, |env, phone| phone.unlock(&words(env, &password)?).map(jboolean::from))
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_unlockKeys(mut env: JNIEnv, _: JClass, keys: JByteArray) -> jboolean {
        run(&mut env, 0, |env, phone| phone.unlock_keys(&bytes(env, &keys)?).map(jboolean::from))
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_keys(mut env: JNIEnv, _: JClass) -> jbyteArray {
        run(&mut env, NONE, |env, phone| give(env, &phone.keys()?))
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_change(mut env: JNIEnv, _: JClass, old: JByteArray, new: JByteArray, clock: jlong) -> jboolean {
        run(&mut env, 0, |env, phone| {
            let (old, new) = (words(env, &old)?, words(env, &new)?);
            phone.change_password(&old, &new, clock as u64 / 1000).map(jboolean::from)
        })
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_lock(mut env: JNIEnv, _: JClass) {
        run(&mut env, (), |_, phone| {
            phone.lock();
            Ok(())
        });
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_password(mut env: JNIEnv, _: JClass, key: JString) -> jbyteArray {
        run(&mut env, NONE, |env, phone| {
            let key: String = env.get_string(&key).map_err(|e| e.to_string())?.into();
            give(env, phone.password(&key)?.as_bytes())
        })
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_earlier(mut env: JNIEnv, _: JClass, key: JString, at: jint) -> jbyteArray {
        run(&mut env, NONE, |env, phone| {
            let key: String = env.get_string(&key).map_err(|e| e.to_string())?.into();
            give(env, phone.earlier(&key, at as usize)?.as_bytes())
        })
    }

    /// What's in a file, as JSON. See `Phone::read_file`.
    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_read0(mut env: JNIEnv, _: JClass, name: JString, file: JByteArray, password: JByteArray) -> jbyteArray {
        run(&mut env, NONE, |env, phone| {
            let name: String = env.get_string(&name).map_err(|e| e.to_string())?.into();
            let password = if password.as_raw().is_null() { None } else { Some(words(env, &password)?) };
            let answer = phone.read_file(&name, &bytes(env, &file)?, password.as_ref().map(|p| p.as_str()))?;
            give(env, &serde_json::to_vec(&answer).map_err(|e| e.to_string())?)
        })
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_backup(mut env: JNIEnv, _: JClass) -> jbyteArray {
        run(&mut env, NONE, |env, phone| give(env, &phone.backup()?))
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_logo(mut env: JNIEnv, _: JClass, key: JString, picture: JByteArray, clock: jlong) {
        run(&mut env, (), |env, phone| {
            let key: String = env.get_string(&key).map_err(|e| e.to_string())?.into();
            phone.add_logo(&key, &bytes(env, &picture)?, clock as u64 / 1000).map(|_| ())
        });
    }

    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_link(mut env: JNIEnv, _: JClass, code: JString, password: JByteArray, name: JString, letter: JByteArray) -> jboolean {
        run(&mut env, 0, |env, phone| {
            let code = Zeroizing::new(String::from(env.get_string(&code).map_err(|e| e.to_string())?));
            let called = String::from(env.get_string(&name).map_err(|e| e.to_string())?);
            let (password, letter) = (words(env, &password)?, bytes(env, &letter)?);
            phone.link(&code, &password, &called, &letter).map(jboolean::from)
        })
    }

    /// The first byte says whether the store changed. After it comes the letter to write, if there is one.
    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_step(mut env: JNIEnv, _: JClass, letter: JByteArray, clock: jlong) -> jbyteArray {
        run(&mut env, NONE, |env, phone| {
            let there = if letter.as_raw().is_null() { None } else { Some(bytes(env, &letter)?) };
            let step = phone.step(there.as_deref().map(Vec::as_slice), clock as u64)?;
            give(env, &[&[u8::from(step.changed)], step.letter.as_deref().unwrap_or_default()].concat())
        })
    }

    /// An icon, `icons::SIZE` by `icons::SIZE`, as RGBA.
    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_icon(mut env: JNIEnv, _: JClass, icon: jint) -> jbyteArray {
        run(&mut env, NONE, |env, phone| {
            phone.shelve();
            match icons::pixels(icon as u16) {
                Some(pixels) => give(env, &pixels),
                None => Ok(NONE),
            }
        })
    }

    /// The texts of the QR codes in a picture from the camera, one on each line.
    #[unsafe(no_mangle)]
    extern "system" fn Java_cc_taskbar_stash_Core_qr(mut env: JNIEnv, _: JClass, grey: JByteArray, width: jint, height: jint) -> jbyteArray {
        run(&mut env, NONE, |env, _| {
            let grey = bytes(env, &grey)?.to_vec();
            let picture = image::GrayImage::from_raw(width as u32, height as u32, grey).ok_or("That isn't a picture.")?;
            give(env, Zeroizing::new(qr::read(&picture).join("\n")).as_bytes())
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_the_same_owner_fits() {
        for (saved, there) in [("github.com", "github.com"), ("accounts.google.com", "mail.google.com"), ("nab.com.au", "ib.nab.com.au"), ("bbc.co.uk", "id.bbc.co.uk"), ("192.168.1.1", "192.168.1.1"), ("sam.github.io", "sam.github.io")] {
            assert!(same_owner(saved, there), "{saved} {there}");
        }
        for (saved, there) in [
            ("github.com", "github.com.evil.example"), ("github.com", "evilgithub.com"), ("nab.com.au", "anz.com.au"), ("com.au", "nab.com.au"), ("sam.github.io", "eve.github.io"),
            ("github.io", "eve.github.io"), ("github.com", "github.co"), ("192.168.1.1", "192.168.1.2"), ("10.0.1.1", "10.9.1.1"), ("", ""), ("localhost", "router"), ("bbc.co.uk", "evil.co.uk"), ("eve.pages.dev", "sam.pages.dev"),
        ] {
            assert!(!same_owner(saved, there), "{saved} {there}");
        }
    }
}
