//! New passwords, from the operating system's own randomness.

use zeroize::Zeroizing;

// Without the ones that are easily mistaken for each other: I l 1 | O 0 o.
const LOWER: &[u8] = b"abcdefghijkmnpqrstuvwxyz";
const UPPER: &[u8] = b"ABCDEFGHJKLMNPQRSTUVWXYZ";
const DIGITS: &[u8] = b"23456789";
const SYMBOLS: &[u8] = b"!@#$%^&*-_=+?.";

pub const SHORTEST: usize = 8;
pub const LONGEST: usize = 64;

/// A whole number below `end`, every one equally likely.
fn below(end: usize) -> Result<usize, String> {
    let end = u32::try_from(end).map_err(|_| "Too many choices.")?;
    // The last, incomplete run of numbers would favour the low ones, so it's thrown away.
    let fair = u32::MAX - u32::MAX % end;
    loop {
        let mut bytes = [0; 4];
        getrandom::fill(&mut bytes).map_err(|e| e.to_string())?;
        let number = u32::from_le_bytes(bytes);
        if number < fair {
            return Ok((number % end) as usize);
        }
    }
}

/// Letters and numbers, with symbols if wanted, and at least one of each kind.
pub fn password(length: usize, symbols: bool) -> Result<Zeroizing<String>, String> {
    let length = length.clamp(SHORTEST, LONGEST);
    let kinds: &[&[u8]] = if symbols { &[LOWER, UPPER, DIGITS, SYMBOLS] } else { &[LOWER, UPPER, DIGITS] };
    let all: Vec<u8> = kinds.concat();
    // Tried again until every kind is in it, which keeps each allowed password equally likely.
    loop {
        let mut made = Zeroizing::new(String::with_capacity(length));
        for _ in 0..length {
            made.push(all[below(all.len())?] as char);
        }
        if kinds.iter().all(|kind| made.bytes().any(|b| kind.contains(&b))) {
            return Ok(made);
        }
    }
}
