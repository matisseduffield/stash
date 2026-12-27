//! The logo lookup. In place of `company_icons` in logins.rs.
use stash::icons::{SIZE, find, pixels};

#[track_caller]
fn same(name: &str, host: &str, other: &str) {
    let found = find(name, host);
    assert!(found.is_some() && found == find(other, ""), "{name} {host} isn't {other}");
}

#[test]
fn logos_can_be_seen() {
    for name in ["Google", "Amazon", "Microsoft", "OpenAI", "Steam", "GitHub", "Discord", "Parsec", "Coinbase", "Battle.net", "X", "PayPal", "myGov", "ABC", "Kaspersky"] {
        let all = pixels(find(name, "").unwrap_or_else(|| panic!("no logo for {name}"))).unwrap();
        assert_eq!(all.len(), SIZE * SIZE * 4);
        assert!(all.chunks(4).any(|p| p[3] > 200 && p[..3].iter().any(|c| *c > 100)), "{name} can't be seen");
    }
    let google = pixels(find("Google", "").unwrap()).unwrap();
    for (what, wanted) in [("red", [234, 67, 53]), ("green", [52, 168, 83]), ("blue", [66, 133, 244])] {
        assert!(google.chunks(4).any(|p| (0..3).all(|i| p[i].abs_diff(wanted[i]) < 20)), "Google has no {what}");
    }
}

#[test]
fn titles_and_sites() {
    for (name, host, other) in [
        ("GitHub (work)", "", "github"), ("My login", "github", "github"), ("discord.com", "", "discord"), ("Hotmail", "", "outlook"),
        ("CBA NetBank", "", "commbank"), ("Savings", "www.my.commbank.com.au", "commbank"), ("NAB Internet Banking", "", "nab"), ("My Telstra", "", "telstra"),
        ("accounts.google.com", "", "google"), ("netflix.com (sam)", "", "netflix"), ("", "com.netflix.mediaclient", "netflix"), ("https://github.com/login", "", "github"),
        ("Netflix", "netflix.de", "netflix"), ("Gmail", "accounts.google.com", "gmail"), ("Jira", "id.atlassian.com", "jira"),
        ("Origin", "originenergy.com.au", "Origin Energy"), ("Rest", "rest.com.au", "Rest Super"), ("ABC", "abc.net.au", "ABC iview"),
    ] {
        same(name, host, other);
    }
}

#[test]
fn a_letter_when_in_doubt() {
    for name in ["", "accplanet", "Router", "Home", "Work", "Bank", "Server", "Express Post", "Shell Cove", "Boost Juice", "Slack Alice", "Orange Council", "Unity Housing", "Sky News", "Flow", "Red Cross"] {
        assert_eq!(find(name, ""), None, "{name}");
    }
    assert_eq!(find("", "orange.example.com"), None);
    assert_eq!(find("", ""), None);
}

#[test]
fn every_logo_opens() {
    let many = include_str!("../assets/logos.txt").lines().count() as u16;
    assert!(many > 6000);
    for icon in 0..many {
        assert!(pixels(icon).is_some_and(|all| all.chunks(4).any(|p| p[3] > 0)), "logo {icon} doesn't open");
    }
}
