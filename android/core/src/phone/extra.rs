//! What the phone does beside showing and saving a login: bringing things in, groups, a look at the passwords, logos and backups.

use super::*;
use crate::{bring::{self, Trouble}, groups::{self, COLOURS, Group}, logins::{self, Compared}, otp::Kind, signs};
use std::collections::{BTreeSet, HashMap};

/// Fewer letters than this can be guessed by trying.
const SHORT: usize = 10;
/// The form for a group takes no more than this either.
const LONGEST_NAME: usize = 24;
/// The logos most people know.
const COMMON: [&str; 44] = [
    "google", "gmail", "youtube", "apple", "microsoft", "outlook", "amazon", "facebook", "instagram", "whatsapp", "tiktok", "x", "reddit", "discord", "telegram", "snapchat",
    "linkedin", "pinterest", "twitch", "steam", "epicgames", "playstation", "xbox", "nintendo", "roblox", "netflix", "spotify", "disneyplus", "paypal", "ebay", "uber", "airbnb",
    "github", "gitlab", "cloudflare", "dropbox", "notion", "slack", "zoom", "adobe", "canva", "openai", "claude", "proton",
];
const TOO_BIG: &str = "That file is too big to be a password export.";
const BIGGEST: usize = 64 << 20;

/// A file that was read, and waits for a yes.
pub(super) struct Coming {
    found: bring::Found,
    /// The same logins with everything a copy of Stash remembers about them. Empty for other apps' files.
    whole: Vec<Login>,
    groups: Vec<Group>,
    links: rows::Links,
    /// Someone's own pictures in a copy.
    logos: Vec<own::Logo>,
    /// Groups the file could become, with the positions of the logins in each.
    folders: Vec<(String, Vec<usize>)>,
}

impl Coming {
    fn copy(contents: Contents, passwords: Passwords) -> Self {
        let logos = own::all(&contents, Some(&passwords));
        let logins = passwords.logins.iter().map(|l| bring::Login {
            title: l.title.clone(),
            username: l.username.clone(),
            password: l.password.clone(),
            url: l.url.clone(),
            notes: l.notes.clone(),
            folder: String::new(),
            changed: l.changed,
        });
        let found = bring::Found { source: "A copy of Stash".into(), logins: logins.collect(), codes: contents.accounts, ..Default::default() };
        Self { found, whole: passwords.logins, groups: contents.groups, links: contents.links, logos, folders: Vec::new() }
    }
}

/// Folders as groups. A folder everything is in says nothing, so then it's the ones inside that count.
fn folders(logins: &[bring::Login]) -> Vec<(String, Vec<usize>)> {
    let paths: Vec<Vec<&str>> = logins.iter().map(|l| l.folder.split('/').map(str::trim).filter(|p| !p.is_empty()).collect()).collect();
    let mut level = 0;
    loop {
        let mut here = paths.iter().filter(|p| !p.is_empty()).map(|p| p.get(level));
        let Some(Some(first)) = here.next() else { break };
        if !here.all(|p| p == Some(first)) || !paths.iter().any(|p| p.len() > level + 1) {
            break;
        }
        level += 1;
    }
    let mut out: Vec<(String, Vec<usize>)> = Vec::new();
    let mut known: HashMap<String, usize> = HashMap::new();
    for (i, path) in paths.iter().enumerate() {
        let Some(name) = path.get(level) else { continue };
        let name = name.chars().take(LONGEST_NAME).collect::<String>().trim_end().to_owned();
        let at = *known.entry(name.to_lowercase()).or_insert(out.len());
        match out.get_mut(at) {
            Some((_, inside)) => inside.push(i),
            None => out.push((name, vec![i])),
        }
    }
    out
}

pub(super) fn put(accounts: &mut Vec<Account>, code: Account) {
    let counter = |a: &Account| if let Kind::Counter { next } = a.kind { Some(next) } else { None };
    // One key is one account. If the rest is different, one of the two was wrong, and the newer one is meant to put that right.
    match accounts.iter_mut().find(|a| a.secret == code.secret) {
        Some(old) => {
            let next = counter(old).max(counter(&code));
            if old.icon.is_none() {
                old.icon.clone_from(&code.icon);
            }
            (old.algorithm, old.digits, old.kind) = (code.algorithm, code.digits, code.kind);
            if let (Kind::Counter { next: now }, Some(next)) = (&mut old.kind, next) {
                *now = next;
            }
        }
        None => accounts.push(code),
    }
}

fn named(groups: &[Group], name: &str) -> Option<usize> {
    let plain = |text: &str| text.trim().to_lowercase();
    groups.iter().position(|group| plain(&group.name) == plain(name))
}

fn colours(groups: &[Group]) -> impl Iterator<Item = usize> + use<> {
    let used: BTreeSet<usize> = groups.iter().map(|g| g.colour % COLOURS.len()).collect();
    (0..COLOURS.len()).filter(move |c| !used.contains(c)).chain((0..COLOURS.len()).cycle())
}

impl Phone {
    /// Reads a file from another app, or a copy of Stash, and says what's in it. Nothing is kept before `bring_in`.
    pub fn read_file(&mut self, name: &str, bytes: &[u8], password: Option<&str>) -> Answer {
        self.open()?;
        self.coming = None;
        if bytes.len() > BIGGEST {
            return Err(TOO_BIG.into());
        }
        let locked = Ok(json!({"locked": true, "stash": vault::is_vault(bytes), "wrong": password.is_some()}));
        let coming = if vault::is_vault(bytes) {
            let Some(password) = password else { return locked };
            match vault::open(bytes, password) {
                Ok((contents, passwords, _)) => Coming::copy(contents, passwords),
                Err(OpenError::WrongPassword) => return locked,
                Err(why) => return Err(why.to_string()),
            }
        } else {
            match bring::read(name, bytes, password, None) {
                Ok(found) => Coming { folders: folders(&found.logins), found, whole: Vec::new(), groups: Vec::new(), links: Default::default(), logos: Vec::new() },
                Err(Trouble::NeedsPassword | Trouble::WrongPassword) => return locked,
                Err(Trouble::Unreadable(why)) => return Err(why),
            }
        };
        let all = self.compared(&coming)?;
        let found = &coming.found;
        let mut seen = BTreeSet::new();
        let logins = all.new.iter().filter_map(|&i| icons::find(&found.logins[i].title, &rows::whole_host(&found.logins[i].url)));
        let icons: Vec<u16> = logins.chain(all.new_codes.iter().filter_map(|&i| icons::find(&found.codes[i].issuer, ""))).filter(|icon| seen.insert(*icon)).take(24).collect();
        let open = self.open()?;
        let groups: Vec<&str> = coming.folders.iter().map(|(name, _)| name.as_str()).chain(coming.groups.iter().map(|g| g.name.as_str())).collect();
        let fresh = groups.iter().filter(|name| named(&open.contents.groups, name).is_none()).count();
        let different: Vec<&str> = all.different.iter().take(12).map(|&(_, at)| open.passwords.logins[at].title.as_str()).collect();
        let out = json!({
            "source": found.source, "passwords": all.new.len(), "codes": all.new_codes.len(), "same": all.same + all.same_codes, "fuller": all.fuller.len(),
            "different": all.different.len(), "names": different, "groups": groups, "fresh": fresh, "own": !coming.groups.is_empty(), "left": found.left, "icons": icons,
        });
        self.coming = Some(coming);
        Ok(out)
    }

    fn compared(&self, coming: &Coming) -> Result<Compared, String> {
        let open = self.open()?;
        Ok(logins::compare(&open.passwords.logins, &open.contents.accounts, &coming.found))
    }

    /// Adds what's new in it. `replace` also takes its passwords where they differ, and the ones here become earlier ones.
    fn bring_in(&mut self, replace: bool, group: bool, now: u64) -> Answer {
        let coming = self.coming.take().ok_or("Choose the file again.")?;
        let all = self.compared(&coming)?;
        let (found, whole) = (&coming.found, &coming.whole);
        let done = self.edit(now, |contents, passwords| {
            let mut taken: BTreeSet<String> = passwords.logins.iter().chain(&passwords.removed).map(|l| l.id.clone()).collect();
            let mut new: Vec<Login> = Vec::with_capacity(all.new.len());
            // Where each login in the file ended up.
            let mut places: Vec<Option<String>> = vec![None; found.logins.len()];
            for &i in &all.new {
                let from = &found.logins[i];
                let mut login = whole.get(i).cloned().unwrap_or_else(|| Login {
                    title: from.title.clone(),
                    username: from.username.clone(),
                    password: from.password.clone(),
                    url: from.url.clone(),
                    notes: from.notes.clone(),
                    changed: from.changed,
                    ..Default::default()
                });
                if login.id.is_empty() || taken.contains(&login.id) {
                    login.id = Login::new_id()?;
                }
                taken.insert(login.id.clone());
                places[i] = Some(login.id.clone());
                new.push(login);
            }
            for &(i, at) in all.different.iter().chain(&all.fuller) {
                places[i] = Some(passwords.logins[at].id.clone());
            }
            logins::place_rest(found, &mut places, &passwords.logins.iter().chain(&new).collect::<Vec<_>>());
            let moved = |id: &String| whole.iter().position(|l| l.id == *id).map(|i| places[i].clone());
            for &i in &all.new_codes {
                put(&mut contents.accounts, found.codes[i].clone());
            }
            // A copy's logins may have new ids here. What a code was matched with goes by those.
            let links = coming.links.iter().filter_map(|(code, login)| Some((code.clone(), match login {
                Some(id) => Some(moved(id)??),
                None => None,
            })));
            for (code, login) in links.chain(logins::joined(found, &places)) {
                contents.links.entry(code).or_insert(login);
            }
            for &(i, at) in &all.fuller {
                passwords.logins[at].fill(&found.logins[i], now);
            }
            for &(i, at) in all.different.iter().filter(|_| replace) {
                passwords.logins[at].set_password(found.logins[i].password.clone(), now);
                passwords.logins[at].fill(&found.logins[i], now);
            }
            for (place, from) in places.iter().zip(whole).filter(|(_, from)| from.icon.is_some()) {
                if let Some(login) = passwords.logins.iter_mut().find(|l| Some(&l.id) == place.as_ref() && l.icon.is_none()) {
                    login.icon.clone_from(&from.icon);
                }
            }
            for (place, from) in places.iter().zip(whole).filter(|(_, from)| !from.passkeys.is_empty()) {
                if let Some(login) = passwords.logins.iter_mut().find(|l| Some(&l.id) == place.as_ref()) {
                    login.passkeys = logins::join_passkeys(&login.passkeys, &from.passkeys);
                }
            }
            passwords.logins.extend(new);
            for code in &found.codes {
                for old in contents.accounts.iter_mut().filter(|a| a.icon.is_none() && a.secret == code.secret) {
                    old.icon.clone_from(&code.icon);
                }
            }
            own::bring(contents, passwords, &coming.logos);
            let mut more = 0;
            if group {
                let mut free = colours(&contents.groups);
                let made = coming.folders.iter().map(|(name, inside)| (name.clone(), None, inside.iter().filter_map(|&i| places[i].clone()).collect::<BTreeSet<_>>()));
                let kept = coming.groups.iter().map(|g| (g.name.clone(), Some(g.colour), g.members.iter().filter_map(|id| moved(id).unwrap_or_else(|| Some(id.clone()))).collect()));
                for (name, colour, members) in made.chain(kept).filter(|(_, colour, members)| colour.is_some() || !members.is_empty()) {
                    match named(&contents.groups, &name) {
                        Some(at) => contents.groups[at].members.extend(members),
                        None => {
                            more += 1;
                            let colour = colour.unwrap_or_else(|| free.next().unwrap_or(0));
                            contents.groups.push(Group { name, colour, members });
                        }
                    }
                }
            }
            Ok(json!({"passwords": all.new.len(), "codes": all.new_codes.len(), "updated": all.fuller.len() + if replace { all.different.len() } else { 0 }, "groups": more}))
        });
        if done.is_err() {
            self.coming = Some(coming);
        }
        done
    }

    /// The whole store, sealed with the master password as it is now.
    pub fn backup(&self) -> Result<Vec<u8>, String> {
        let open = self.open()?;
        Ok(vault::seal(&open.contents, Some(&open.passwords), &open.lock)?.bytes)
    }

    /// One of the passwords a login had before.
    pub fn earlier(&self, key: &str, at: usize) -> Result<Zeroizing<String>, String> {
        let login = self.unique(key)?.login.ok_or("There's no password for this.")?;
        self.open()?.passwords.logins[login].earlier.get(at).map(|one| one.password.clone()).ok_or_else(|| "That isn't here any more.".into())
    }

    /// Takes a picture in as a logo of someone's own, for this login and everything else with its name.
    pub fn add_logo(&mut self, key: &str, picture: &[u8], now: u64) -> Answer {
        // A code that was just added may belong to a login by now.
        let row = self.open()?.rows.iter().find(|row| row.ids.iter().any(|id| id == key)).ok_or("That isn't here any more.")?.clone();
        let logo = own::Logo::make(picture, &row.name.replace([',', ';'], " "))?;
        let kept = format!("{}{}", own::KEPT, logo.id);
        self.edit(now, |contents, passwords| {
            if !own::add(contents, Some(passwords), logo) {
                return Err(format!("There's room for {} logos of your own. Remove one first.", own::MOST));
            }
            dress(&row, Some(kept), contents, passwords);
            Ok(Value::Null)
        })
    }

    pub(super) fn more(&mut self, what: &str, ask: &Value, now: u64) -> Answer {
        let text = |name: &str| ask[name].as_str().unwrap_or_default().to_owned();
        match what {
            "bring in" => self.bring_in(ask["replace"] == true, ask["group"] == true, now),
            "leave" => {
                self.coming = None;
                Ok(Value::Null)
            }
            "groups" => {
                let open = self.open()?;
                let row = Some(text("key")).filter(|key| !key.is_empty()).map(|key| self.unique(&key)).transpose()?;
                let shown = |group: &Group| {
                    let within: Vec<&Row> = open.rows.iter().filter(|row| group.has(row)).collect();
                    // Four different ones, so two logins for the same site show its logo once.
                    let mut first: Vec<&&Row> = Vec::new();
                    for row in &within {
                        if first.len() < 4 && !first.iter().any(|one| if row.icon.is_some() { one.icon == row.icon } else { one.name == row.name }) {
                            first.push(row);
                        }
                    }
                    let first: Vec<Value> = first.iter().map(|row| json!({"name": row.name, "icon": row.icon})).collect();
                    json!({"name": group.name, "colour": group.colour % COLOURS.len(), "rgb": group.rgb(), "many": within.len(), "first": first, "has": row.is_some_and(|row| group.has(row))})
                };
                Ok(open.contents.groups.iter().map(shown).collect())
            }
            "colours" => Ok(json!(COLOURS)),
            // A new one, or what was changed about the one that `was` called something: its name, its colour, and the keys of what was
            // `put` in it and taken `out`. Whatever isn't said stays as it is by now. `members` are the keys of all that's in it.
            "group" => {
                let was = text("was");
                let name = ask["name"].as_str().map(|name| name.trim().chars().take(LONGEST_NAME).collect::<String>().trim().to_owned());
                if name.as_ref().map_or(was.is_empty(), String::is_empty) {
                    return Err("It needs a name.".into());
                }
                let keys = |what: &str| ask[what].as_array().map(|keys| keys.iter().filter_map(Value::as_str).collect::<BTreeSet<_>>());
                let (all, put, out) = (keys("members"), keys("put").unwrap_or_default(), keys("out").unwrap_or_default());
                let said = |row: &Row| {
                    // A code may belong to a login by now, and then its key is another.
                    let among = |keys: &BTreeSet<&str>| row.ids.iter().any(|id| keys.contains(id.as_str()));
                    if among(&put) { Some(true) } else if among(&out) { Some(false) } else { all.as_ref().map(among) }
                };
                let members: Vec<(Row, bool)> = self.open()?.rows.iter().filter_map(|row| Some((row.clone(), said(row)?))).collect();
                self.edit(now, |contents, _| {
                    let at = if was.is_empty() { None } else { Some(named(&contents.groups, &was).ok_or("That isn't here any more.")?) };
                    if name.as_ref().is_some_and(|name| groups::taken(&contents.groups, name, at)) {
                        return Err("There's a group called that already.".into());
                    }
                    let free = colours(&contents.groups).next().unwrap_or(0);
                    let at = at.unwrap_or(contents.groups.len());
                    if at == contents.groups.len() {
                        contents.groups.push(Group { colour: free, ..Default::default() });
                    }
                    let group = &mut contents.groups[at];
                    if let Some(name) = name {
                        group.name = name;
                    }
                    if let Some(colour) = ask["colour"].as_u64() {
                        group.colour = colour as usize % COLOURS.len();
                    }
                    for (row, on) in members {
                        group.set(&row, on);
                    }
                    Ok(Value::Null)
                })
            }
            // Only the group goes, never what's in it.
            "ungroup" => self.edit(now, |contents, _| {
                let at = named(&contents.groups, &text("name")).ok_or("That isn't here any more.")?;
                contents.groups.remove(at);
                Ok(Value::Null)
            }),
            "sort" => {
                let new = { let open = self.open()?; groups::suggest(&open.rows, &open.contents.groups) };
                if new.is_empty() {
                    return Ok(json!(0));
                }
                let many = new.len();
                self.edit(now, |contents, _| {
                    for group in new {
                        match named(&contents.groups, &group.name) {
                            Some(at) => contents.groups[at].members.extend(group.members),
                            None => contents.groups.push(group),
                        }
                    }
                    Ok(json!(many))
                })
            }
            "member" => {
                let row = self.unique(&text("key"))?.clone();
                self.edit(now, |contents, _| {
                    let at = named(&contents.groups, &text("name")).ok_or("That isn't here any more.")?;
                    contents.groups[at].set(&row, ask["on"] == true);
                    Ok(Value::Null)
                })
            }
            "earlier" => {
                let login = self.unique(&text("key"))?.login.ok_or("There's no password for this.")?;
                Ok(self.open()?.passwords.logins[login].earlier.iter().map(|one| json!(one.until)).collect())
            }
            "checkup" => {
                let open = self.open()?;
                let logins = &open.passwords.logins;
                let mut same: BTreeMap<&str, Vec<usize>> = BTreeMap::new();
                for (at, login) in logins.iter().enumerate().filter(|(_, l)| !l.password.is_empty()) {
                    same.entry(&login.password).or_default().push(at);
                }
                let mut same: Vec<Vec<usize>> = same.into_values().filter(|all| all.len() > 1).collect();
                same.sort_by_key(|all| (std::cmp::Reverse(all.len()), all[0]));
                let few = |login: &Login| !login.password.is_empty() && login.password.chars().take(SHORT).count() < SHORT;
                let weak = |login: &Login| login.password.chars().count() >= SHORT && strength::of(&login.password, &[&login.title, &login.username]) == strength::Strength::Weak;
                let row = |at: usize| open.rows.iter().find(|row| row.login == Some(at)).map(|row| json!({"key": row.key(), "name": row.name, "user": row.shown, "icon": row.icon}));
                let those = |fits: &dyn Fn(&Login) -> bool| (0..logins.len()).filter(|&at| fits(&logins[at])).filter_map(row).collect::<Vec<_>>();
                Ok(json!({"reused": same.into_iter().map(|all| all.into_iter().filter_map(row).collect::<Vec<_>>()).collect::<Vec<_>>(), "short": those(&few), "easy": those(&weak), "all": those(&|login| !login.password.is_empty()).len()}))
            }
            // Numbers for `icon`: someone's own, the plain ones, and the logos, with those in use first.
            "logos" => {
                let open = self.open()?;
                let search = text("search");
                let colour = ask["colour"].as_u64().unwrap_or(0) as usize;
                let plain = if search.trim().is_empty() { (0..signs::MANY).collect() } else { signs::search(&search) };
                let logos: Vec<u16> = if search.trim().is_empty() {
                    let mut seen = BTreeSet::new();
                    let used = open.rows.iter().filter_map(|row| row.icon).filter(|&icon| usize::from(icon) < icons::many());
                    used.chain(COMMON.iter().filter_map(|name| icons::chosen(name))).chain(0..icons::many() as u16).filter(|icon| seen.insert(*icon)).collect()
                } else {
                    icons::search(&search)
                };
                Ok(json!({"own": icons::search_own(&search), "plain": plain.into_iter().map(|which| icons::plain(which, colour)).collect::<Vec<_>>(), "logos": logos}))
            }
            // The logos that are kept under those names, or null.
            "named" => Ok(json!(ask["names"].as_array().map(|names| names.iter().map(|name| icons::chosen(name.as_str().unwrap_or(""))).collect::<Vec<_>>()).unwrap_or_default())),
            "label" => Ok(json!(icons::label(ask["icon"].as_u64().unwrap_or(0) as u16))),
            // What an icon is kept as. Its number can change, but this doesn't.
            "kept" => Ok(json!(icons::kept_as(ask["icon"].as_u64().unwrap_or(0) as u16))),
            // The icon a form would get: the one picked in it, or the one it had, or else what its name and its site say, which `named` is about.
            "look" => {
                let open = self.open()?;
                let had = || {
                    let row = self.unique(&text("key")).ok()?;
                    let login = row.login.and_then(|at| open.passwords.logins[at].icon.clone());
                    login.or_else(|| row.code.and_then(|at| open.contents.accounts[at].icon.clone()))
                };
                let kept = ask["logo"].as_str().map(str::to_owned).or_else(had);
                let (title, host) = (text("title"), rows::whole_host(&text("url")));
                let name = if title.trim().is_empty() { &host } else { &title };
                let picked = kept.as_deref().and_then(icons::chosen);
                Ok(json!({"icon": picked.or_else(|| icons::find(name, &host)), "named": picked.is_none()}))
            }
            // How many are shown with that logo, by its name or because it was picked.
            "worn" => Ok(json!(self.open()?.rows.iter().filter(|row| row.icon.is_some() && row.icon.map(u64::from) == ask["icon"].as_u64()).count())),
            "drop logo" => {
                let logo = icons::own(ask["icon"].as_u64().unwrap_or(0) as u16).ok_or("That isn't here any more.")?;
                self.edit(now, |contents, passwords| {
                    own::remove(contents, Some(passwords), &logo.id);
                    Ok(Value::Null)
                })
            }
            _ => Err(format!("Nobody knows what \"{what}\" is.")),
        }
    }
}

/// A line has the login's icon, unless only its code has one. So both get it, or it wouldn't be seen.
fn dress(row: &Row, kept: Option<String>, contents: &mut Contents, passwords: &mut Passwords) {
    if let Some(at) = row.login {
        passwords.logins[at].icon.clone_from(&kept);
    }
    if let Some(at) = row.code {
        contents.accounts[at].icon = kept;
    }
}
