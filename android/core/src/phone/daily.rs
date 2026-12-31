//! A copy somewhere else, every day. The store is copied just as it lies there, sealed with the master password, so this needs neither
//! that nor any key, and works while Stash is locked. The app does the reading and writing, as only Android gets at those places. What
//! may be written over or thrown out is decided here.

use super::{Answer, Phone};
use crate::vault;
use base64::{Engine, engine::general_purpose::STANDARD};
use serde_json::{Value, json};
use std::fs;

/// How many days' copies a folder has.
pub const KEPT: usize = 14;

/// A copy's day and which one of that day it is, from its name. Android puts the number there itself if a name is taken.
fn when(name: &str) -> Option<(&str, usize)> {
    let day = name.strip_prefix("Stash copy ")?.strip_suffix(".vault")?;
    let (day, n) = match day.split_once(" (") {
        Some((day, n)) => (day, n.strip_suffix(')')?.parse().ok()?),
        None => (day, 1),
    };
    (day.len() == 10 && day.bytes().enumerate().all(|(i, b)| if i == 4 || i == 7 { b == b'-' } else { b.is_ascii_digit() })).then_some((day, n))
}

impl Phone {
    /// The store for a copy. Nothing if it can't be told for sure, while Stash is locked, that it's whole: a damaged one must never
    /// take a good copy's place. The copy of the last save beside it is the same byte for byte, unless something went wrong.
    pub fn sealed(&self) -> Result<Option<Vec<u8>>, String> {
        let there = fs::read(vault::file(&self.folder)).ok().filter(|bytes| vault::is_vault(bytes) && !vault::is_broken(bytes));
        let latest = fs::read(vault::backups(&self.folder).join("vault latest.dat")).ok();
        match there {
            Some(bytes) if latest.as_ref() == Some(&bytes) => Ok(Some(bytes)),
            _ if self.open.is_some() => self.backup().map(Some),
            _ => Ok(None),
        }
    }

    /// `start` is how a file begins, or nothing if it can't be read. Another phone's or PC's copies are theirs.
    fn whose(&self, start: &Value) -> &'static str {
        let Some(start) = start.as_str().and_then(|text| STANDARD.decode(text).ok()) else { return "unknown" };
        if start.is_empty() {
            return "empty";
        }
        // What it is comes first, and then the salt, which every store has its own of.
        match start.get(8..24).filter(|_| vault::is_vault(&start)) {
            Some(salt) if vault::stores(&self.folder).contains(salt) => "ours",
            Some(_) => "theirs",
            None => "other",
        }
    }

    pub(super) fn daily(&self, what: &str, ask: &Value) -> Answer {
        if what == "whose" {
            return Ok(json!(self.whose(&ask["start"])));
        }
        // What today's copy is to be called in a folder with these files, which of them are today's from here, and which are too many.
        // A copy from a day that's still to come stays: the clock was wrong then.
        let today = ask["day"].as_str().unwrap_or_default();
        let files: Vec<(&str, usize, usize)> = ask["files"].as_array().into_iter().flatten().enumerate().filter_map(|(at, file)| {
            let (day, n) = when(file["name"].as_str()?)?;
            Some((day, n, at))
        }).collect();
        let n = (1..1000).find(|n| !files.iter().any(|file| (file.0, file.1) == (today, *n))).ok_or("There's no room in that folder.")?;
        let name = if n == 1 { format!("Stash copy {today}.vault") } else { format!("Stash copy {today} ({n}).vault") };
        let mut ours: Vec<_> = files.into_iter().filter(|file| file.0 <= today && self.whose(&ask["files"][file.2]["start"]) == "ours").collect();
        ours.sort_by(|a, b| b.cmp(a));
        let (now, before): (Vec<_>, Vec<_>) = ours.into_iter().partition(|file| file.0 == today);
        let at = |files: &[(&str, usize, usize)]| files.iter().map(|file| file.2).collect::<Vec<_>>();
        Ok(json!({"name": name, "today": at(&now), "old": at(before.get(KEPT - 1..).unwrap_or_default())}))
    }
}
