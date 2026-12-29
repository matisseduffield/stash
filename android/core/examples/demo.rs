//! A store with made-up accounts, to try the app with. Its master password is "made-up only".
use serde_json::json;
use stash::phone::Phone;

fn main() {
    let folder = std::path::PathBuf::from(std::env::args().nth(1).expect("a folder"));
    let mut phone = Phone::new(&folder);
    let now = 1_798_500_000;
    phone.create("made-up only", now).unwrap();
    for (title, user, url, code, notes) in [
        ("Discord", "alexplays", "discord.com", "JBSWY3DPEHPK3PXP", ""), ("GitHub", "alex@example.com", "github.com", "GEZDGNBVGY3TQOJQ", "Recovery codes in the drawer"),
        ("Gmail", "alex.r@example.com", "gmail.com", "MFRGGZDFMZTWQ2LK", ""), ("Amazon", "alex@example.com", "amazon.com.au", "", ""), ("Dropbox", "alex@example.com", "dropbox.com", "", ""),
        ("Netflix", "alex@example.com", "netflix.com", "", "Shared with Sam"), ("Spotify", "sam.wren", "spotify.com", "", ""), ("PayPal", "alex@example.com", "paypal.com", "", ""), ("Reddit", "quietfern", "reddit.com", "", ""),
        ("Slack", "alex@example.com", "slack.com", "", ""), ("Figma", "alex@example.com", "figma.com", "", ""), ("LinkedIn", "alex@example.com", "linkedin.com", "", ""), ("Telstra", "0400 000 000", "telstra.com.au", "", ""),
        ("Twitch", "alexplays", "twitch.tv", "NB2W45DFOIZA====", ""), ("eBay", "alex_sells", "ebay.com.au", "", ""), ("WhatsApp", "0400 000 000", "whatsapp.com", "", ""), ("Corner Bakery", "alex", "cornerbakery.example", "", ""),
        ("GitHub", "alex-work@example.com", "github.com", "", ""),
    ] {
        let made = phone.call("make", &json!({"length": 20, "symbols": true}), now * 1000).unwrap();
        let code = code.trim_end_matches('=');
        phone.call("save", &json!({"title": title, "username": user, "password": made, "url": url, "code": code, "notes": notes}), now * 1000).unwrap();
    }
    println!("{} rows", phone.call("rows", &json!({}), now * 1000).unwrap().as_array().unwrap().len());
}
