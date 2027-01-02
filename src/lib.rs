//! Everything that has nothing to do with windows on screen, so it can be tested on its own.
/// Shown everywhere the app names itself. File formats don't depend on it.
pub const NAME: &str = "Stash";

pub mod bring;
pub mod ente;
pub mod groups;
pub mod icons;
pub mod keepass;
pub mod logins;
pub mod make;
pub mod otp;
pub mod own;
pub mod qr;
pub mod rows;
pub mod signs;
pub mod site;
pub mod sounds;
pub mod step;
#[cfg(windows)]
pub mod store;
pub mod strength;
pub mod vault;

/// The Microsoft Store is only on Windows. On Linux whoever brought the app may bring new versions as well, unless that's our own package
/// or someone unpacked it: those get them like on Windows.
#[cfg(not(windows))]
pub mod store {
    use std::{path::{Path, PathBuf}, sync::OnceLock};

    /// Where this program is. It's looked up once, at the start: when a new version has taken its place the system calls it something else.
    pub fn own_program() -> Option<&'static Path> {
        static OWN: OnceLock<Option<PathBuf>> = OnceLock::new();
        OWN.get_or_init(|| std::env::current_exe().ok()).as_deref()
    }
    pub fn from_store() -> bool {
        static ANSWER: OnceLock<bool> = OnceLock::new();
        *ANSWER.get_or_init(|| own_program().is_none_or(|own| renew::brought(super::NAME, own) == renew::Brought::Theirs))
    }
    pub fn came_along() -> bool { false }
    pub fn keep_folder(_: &std::path::Path) {}
}
