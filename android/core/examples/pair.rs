//! What a PC would show and leave behind, made up: pair.rs <folder>. The PC's master password is "made-up pc".
use stash::{logins::{Login, Passwords}, step::Notebook, vault::Contents};
use zeroize::Zeroizing;

fn main() {
    let folder = std::path::PathBuf::from(std::env::args().nth(1).expect("a folder"));
    let mut book = Notebook::new("made-up pc").unwrap();
    book.settle("a pc", "Alex's PC", "pc", 0).unwrap();
    let mut open = Passwords::default();
    open.logins.push(Login { id: "from-the-pc".into(), title: "Steam".into(), username: "alexplays".into(), password: Zeroizing::new("made up on the PC".into()), url: "store.steampowered.com".into(), ..Default::default() });
    let step = book.step(None, &mut Contents::default(), &mut open, 1_798_500_000_000).unwrap();
    std::fs::write(folder.join("Stash phone.step"), step.letter.unwrap()).unwrap();
    std::fs::write(folder.join("code.txt"), &*book.code()).unwrap();
    // Then the PC gets another master password, "made-up newer", and throws that login out.
    let mut contents = Contents::default();
    book.again("made-up newer").unwrap();
    let gone = open.logins.pop().unwrap();
    open.removed.push(gone);
    let step = book.step(None, &mut contents, &mut open, 1_798_500_001_000).unwrap();
    std::fs::write(folder.join("newer.step"), step.letter.unwrap()).unwrap();
    std::fs::write(folder.join("newer.txt"), &*book.code()).unwrap();
}
