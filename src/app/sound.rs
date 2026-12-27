//! Sounds go through here, so one switch turns them all off.

use super::platform;
use stash::sounds::{Sound, wav};
use std::cell::Cell;

thread_local! {
    static ON: Cell<bool> = const { Cell::new(false) };
    #[cfg(test)]
    pub static HEARD: Cell<Option<Sound>> = const { Cell::new(None) };
}

pub fn settle(on: bool) {
    ON.set(on);
}

pub fn play(which: Sound) {
    if ON.get() {
        #[cfg(test)]
        HEARD.set(Some(which));
        platform::play(wav(which));
    }
}
