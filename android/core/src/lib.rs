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
pub mod strength;
pub mod vault;

pub mod step;
pub mod phone;
mod wiping;

/// Whatever is given back is wiped first, the same as in Stash on Windows.
#[global_allocator]
static MEMORY: wiping::Wiping = wiping::Wiping(std::alloc::System);
