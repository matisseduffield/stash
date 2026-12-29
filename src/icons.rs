//! Company logos, built in so nothing has to be fetched. See `assets/LOGO-CREDITS.txt` for where they come from.
//! `assets/logos.txt` has a line per logo: where its picture (lossless WebP) lies, its name, its other names and its sites (tests/make_icons.py).

use crate::{groups::COLOURS, own::{self, Shelf}, signs};
use std::{borrow::Cow, cell::RefCell, collections::HashMap, sync::OnceLock};

pub const SIZE: usize = 52;

/// Words people add to a title that don't change whose login it is: "My Telstra", "NAB Internet Banking", "GitHub (work)".
const EXTRA: &[&str] = &[
    "my", "the", "account", "accounts", "login", "logins", "log", "in", "signin", "sign", "online", "app", "website", "web", "site", "portal", "com", "au",
    "www", "australia", "australian", "aus", "aust", "work", "personal", "private", "business", "home", "family", "shared", "old", "new", "main", "alt",
    "second", "admin", "password", "2fa", "mfa", "code", "internet", "netbank", "netbanking", "banking", "id", "email", "mobile", "user", "me", "and", "s", "credit", "card",
];

/// Sign-in pages many products share. A title that names one of those products says more than the address does.
const SHARED: &[&str] = &["google", "microsoft", "apple", "amazon", "facebook", "atlassian", "yahoo", "zoho", "sony", "adobe"];

static LOGOS: &[u8] = include_bytes!("../assets/logos.bin");

/// From here on come those of someone's own.
const OWN: u16 = 40_000;
const _: () = assert!(own::MOST * 2 < (PLAIN - OWN) as usize);
/// From here on come the plain ones from `signs`, each in every colour.
const PLAIN: u16 = 50_000;
/// What a chosen plain one is kept as starts with this, which no logo's name does.
const PLAIN_NAME: &str = "plain:";

thread_local! {
    /// Those of someone's own, for as long as they're open. Only what draws needs them, which is all on one thread.
    static SHELF: RefCell<Shelf> = RefCell::default();
}

struct Set {
    /// What each logo is called, and where to find it by that.
    own: Vec<&'static str>,
    at: HashMap<&'static str, u16>,
    /// Where each logo's picture lies in `LOGOS`.
    places: Vec<(usize, usize)>,
    /// Names, and whether a longer title may start with it. Everyday words and very short names have to be the whole title.
    names: HashMap<&'static str, (u16, bool)>,
    sites: HashMap<&'static str, u16>,
    /// The address each logo's own site most likely has.
    homes: HashMap<u16, &'static str>,
    shared: Vec<u16>,
}

fn set() -> &'static Set {
    static SET: OnceLock<Set> = OnceLock::new();
    SET.get_or_init(|| {
        let mut set = Set { own: Vec::new(), at: HashMap::new(), places: Vec::new(), names: HashMap::new(), sites: HashMap::new(), homes: HashMap::new(), shared: Vec::new() };
        let lines: Vec<Vec<&'static str>> = include_str!("../assets/logos.txt").lines().map(|line| line.split(' ').collect()).collect();
        for (at, words) in lines.iter().enumerate() {
            let number = |i: usize| words.get(i).and_then(|w| w.parse().ok()).unwrap_or(0);
            set.places.push((number(0), number(1)));
            let name = words.get(2).map_or("", |own| own.trim_start_matches(['~', '=']));
            set.own.push(name);
            set.at.entry(name).or_insert(at as u16);
            // A logo's own name beats another one's nickname.
            if let Some(own) = words.get(2).filter(|own| !own.starts_with('~')) {
                set.names.insert(own.trim_start_matches('='), (at as u16, !own.starts_with('=')));
            }
        }
        for (at, words) in lines.iter().enumerate() {
            let own = words.get(2).map_or("", |own| own.trim_start_matches(['~', '=']));
            let sites = || words.iter().skip(3).filter(|word| word.contains('.'));
            let named = |ending: &str| sites().find(|site| site.strip_suffix(ending) == Some(own));
            if let Some(home) = named(".com").or_else(|| named(".com.au")).or_else(|| sites().next()) {
                set.homes.insert(at as u16, home);
            }
            for word in words.iter().skip(3) {
                if word.contains('.') {
                    set.sites.insert(word, at as u16);
                } else {
                    set.names.entry(word.trim_start_matches('=')).or_insert((at as u16, !word.starts_with('=')));
                }
            }
        }
        set.shared = SHARED.iter().filter_map(|name| set.names.get(name)).map(|(at, _)| *at).collect();
        set
    })
}

/// Puts these in the place of the ones of someone's own there were. True if they aren't the same: then nothing that was drawn counts.
pub fn put(logos: Vec<own::Logo>) -> bool {
    SHELF.with_borrow_mut(|shelf| {
        let new = shelf.logos != logos;
        if new {
            *shelf = Shelf::new(logos);
        }
        new
    })
}

pub fn is_own(icon: u16) -> bool {
    (OWN..PLAIN).contains(&icon)
}

/// Someone's own, in the order they're kept in.
pub fn all_own() -> Vec<u16> {
    (0..SHELF.with_borrow(|shelf| shelf.logos.len())).map(|at| OWN + at as u16).collect()
}

/// The one of someone's own that this is.
pub fn own(icon: u16) -> Option<own::Logo> {
    let at = usize::from(icon.checked_sub(OWN).filter(|_| is_own(icon))?);
    SHELF.with_borrow(|shelf| shelf.logos.get(at).cloned())
}

pub fn squash(text: &str) -> String {
    text.chars().filter(|c| c.is_alphanumeric()).flat_map(char::to_lowercase).collect()
}

/// The logo of a web address, or of whatever it's under: "ib.nab.com.au" is nab.com.au.
fn site(host: &str) -> Option<u16> {
    let host = host.trim_end_matches('.');
    std::iter::successors(Some(host), |rest| rest.split_once('.').map(|(_, rest)| rest)).filter(|rest| rest.contains('.')).find_map(|rest| set().sites.get(rest)).copied()
}

/// The name in an address that no logo lists: "netflix" in "www.netflix.de". Everyday words don't count, as anyone may own those.
fn site_name(host: &str) -> Option<u16> {
    let labels: Vec<&str> = host.split('.').filter(|l| !l.is_empty()).collect();
    let last = labels.len().checked_sub(1)?;
    let two_part = last > 1 && labels[last].len() == 2 && ["com", "co", "net", "org", "gov", "edu", "ac", "id", "asn"].contains(&labels[last - 1]);
    let label = labels[last.saturating_sub(if two_part { 2 } else { 1 })];
    set().names.get(squash(label).as_str()).filter(|(_, starts)| *starts).map(|(at, _)| *at)
}

/// The icon for a login, by its title and its site ("my.nab.com.au"; just "nab" also does). When in doubt there's none: a letter
/// is better than someone else's logo.
pub fn find(name: &str, host: &str) -> Option<u16> {
    let (title, bare, words) = parts(name);
    let own = |find: &dyn Fn(&Shelf) -> Option<usize>| SHELF.with_borrow(find).map(|at| OWN + at as u16);
    own(&|shelf| shelf.find(&title, &bare, host.trim().to_lowercase().trim_end_matches('.'))).or_else(|| built_in(name, host)).or_else(|| own(&|shelf| shelf.begins(&words)))
}

/// A title in small letters, the same without the words that say nothing, and each word.
pub fn parts(name: &str) -> (String, String, Vec<String>) {
    let words: Vec<String> = name.split(|c: char| !c.is_alphanumeric() && c != '\'' && c != '’').map(squash).filter(|w| !w.is_empty()).collect();
    let bare = words.iter().filter(|w| !EXTRA.contains(&w.as_str()) && w.parse::<u32>().is_err()).map(String::as_str).collect();
    (squash(name), bare, words)
}

fn built_in(name: &str, host: &str) -> Option<u16> {
    let names = &set().names;
    let host = host.trim().to_lowercase();
    // Some exports use the address as the title, or an Android app's name, which is an address backwards.
    let first = name.trim().split_once("://").map_or(name.trim(), |(_, rest)| rest).split([' ', '/', '(']).next().unwrap_or_default().to_lowercase();
    let address = |text: &str| -> Option<String> {
        let text = text.rsplit('@').next().unwrap_or_default();
        let labels: Vec<&str> = text.split('.').collect();
        if labels.len() < 2 || labels.iter().any(|l| l.is_empty()) {
            return None;
        }
        let backwards = labels.len() > 2 && ["com", "au", "org", "net", "io", "co", "tv", "me"].contains(&labels[0]);
        Some(if backwards { labels.into_iter().rev().collect::<Vec<_>>().join(".") } else { text.to_owned() })
    };
    let (title, bare, words) = parts(name);
    let exact = names.get(title.as_str()).copied();
    let from_site = address(&host).as_deref().and_then(site);
    // Without a title of its own a login is called after its address, which then says nothing more.
    let exact = exact.filter(|_| from_site.is_none() || !host.split('.').any(|label| squash(label) == title));
    match (exact, from_site) {
        // "Gmail" at accounts.google.com is Gmail, and "Origin" at originenergy.com.au isn't the other Origin.
        (Some((at, distinct)), Some(site)) => return Some(if distinct || set().shared.contains(&site) { at } else { site }),
        (Some((at, _)), None) => return Some(at),
        (None, Some(site)) if !set().shared.contains(&site) => return Some(site),
        _ => {}
    }
    names.get(bare.as_str()).map(|(at, _)| *at)
        .or_else(|| (1..words.len()).rev().map(|n| words[..n].concat()).filter(|start| start.len() >= 4).find_map(|start| names.get(start.as_str()).filter(|(_, starts)| *starts).map(|(at, _)| *at)))
        .or(from_site)
        .or_else(|| address(&first).and_then(|address| site(&address).or_else(|| site_name(&address))))
        .or_else(|| site_name(&host))
}

/// A plain icon in one of the group colours.
pub fn plain(which: usize, colour: usize) -> u16 {
    PLAIN + (which * COLOURS.len() + colour % COLOURS.len()) as u16
}

/// Which plain one that is, and in which colour.
pub fn is_plain(icon: u16) -> Option<(usize, usize)> {
    let at = usize::from(icon.checked_sub(PLAIN)?);
    Some((at / COLOURS.len(), at % COLOURS.len()))
}

/// How many logos there are.
pub fn many() -> usize {
    set().places.len()
}

/// What a chosen icon is kept as. Places among the logos change when there are more, but this doesn't.
pub fn kept_as(icon: u16) -> String {
    if let Some(own) = own(icon) {
        return format!("{}{}", own::KEPT, own.id);
    }
    match is_plain(icon) {
        Some((which, colour)) => format!("{PLAIN_NAME}{}:{colour}", signs::about(which).map_or("", |(name, _)| name)),
        None => set().own.get(usize::from(icon)).copied().unwrap_or_default().to_owned(),
    }
}

/// The icon that was kept as this. None if this version doesn't have it.
pub fn chosen(kept: &str) -> Option<u16> {
    let own = |find: &dyn Fn(&Shelf) -> Option<usize>| SHELF.with_borrow(find).map(|at| OWN + at as u16);
    if let Some(id) = kept.strip_prefix(own::KEPT) {
        return own(&|shelf| shelf.by_id(id));
    }
    // A logo that isn't built in any more may be one of someone's own by now.
    let Some(rest) = kept.strip_prefix(PLAIN_NAME) else { return set().at.get(kept).copied().or_else(|| own(&|shelf| shelf.by_name(kept))) };
    let (name, colour) = rest.split_once(':')?;
    Some(plain(signs::called(name)?, colour.parse().ok()?))
}

/// What to call it.
pub fn label(icon: u16) -> Cow<'static, str> {
    if let Some(own) = own(icon) {
        return own.name.into();
    }
    match is_plain(icon) {
        Some((which, _)) => signs::about(which).map_or("", |(name, _)| name).into(),
        None => set().own.get(usize::from(icon)).copied().unwrap_or_default().into(),
    }
}

/// The logos with this in one of their names, best first.
pub fn search(text: &str) -> Vec<u16> {
    let text = squash(text);
    if text.is_empty() {
        return Vec::new();
    }
    let mut found: Vec<(u8, usize, u16)> = Vec::new();
    for (at, own) in set().own.iter().enumerate() {
        let rank = if *own == text { 0 } else if own.starts_with(&text) { 2 } else if own.contains(&text) { 4 } else { continue };
        found.push((rank, own.len(), at as u16));
    }
    for (name, (at, _)) in &set().names {
        if *name == text {
            found.push((1, name.len(), *at));
        } else if name.starts_with(&text) {
            found.push((3, name.len(), *at));
        }
    }
    found.sort_unstable();
    let mut seen = std::collections::HashSet::new();
    found.into_iter().map(|(.., at)| at).filter(|at| seen.insert(*at)).collect()
}

/// Someone's own with this in one of their names, or all of them.
pub fn search_own(text: &str) -> Vec<u16> {
    let text = squash(text);
    let fits = |icon: &u16| own(*icon).is_some_and(|own| text.is_empty() || std::iter::once(&own.name).chain(&own.also).any(|name| squash(name).contains(&text)));
    all_own().into_iter().filter(fits).collect()
}

/// The address of the site a logo belongs to, if it's known.
pub fn home(icon: u16) -> Option<&'static str> {
    set().homes.get(&icon).copied()
}

/// The logo's pixels as RGBA, `SIZE` by `SIZE`.
pub fn pixels(icon: u16) -> Option<Vec<u8>> {
    if let Some(own) = own(icon) {
        return own.pixels();
    }
    if let Some((which, colour)) = is_plain(icon) {
        return signs::pixels(which, colour);
    }
    let &(start, length) = set().places.get(icon as usize)?;
    let picture = image::load_from_memory(LOGOS.get(start..start + length)?).ok()?.into_rgba8();
    (picture.dimensions() == (SIZE as u32, SIZE as u32)).then(|| picture.into_raw())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_chosen_icon_is_found_again() {
        assert!(many() < usize::from(OWN));
        for icon in [find("Google", "").unwrap(), find("Discord", "").unwrap(), plain(9, 5), plain(signs::MANY - 1, 7)] {
            assert_eq!(chosen(&kept_as(icon)), Some(icon));
            assert!(pixels(icon).is_some());
        }
        assert_eq!(chosen("no such logo"), None);
        assert_eq!(chosen("plain:game:x"), None);
        assert_eq!(chosen("plain:nothing:1"), None);
        // No two logos are kept as the same.
        assert!((0..many() as u16).all(|icon| chosen(&kept_as(icon)) == Some(icon)));
    }

    #[test]
    fn logos_are_looked_up_by_name() {
        assert_eq!(search("goog")[0], find("Google", "").unwrap());
        assert_eq!(label(search("Discord")[0]), "discord");
        assert!(search("  ").is_empty() && search("qqqqzz").is_empty());
    }
}
