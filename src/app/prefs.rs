//! The settings themselves, a section at a time: how it opens, how the popup looks, and how it's kept safe.

use super::{settings::*, *};

/// Where the app's own picture is kept among the logos.
const OWN_PICTURE: u16 = u16::MAX;

impl App {
    /// What the rest of the drawing goes by. Asked for whenever something is opened, as Windows may have changed its mind.
    pub fn settle(&self) {
        motion::settle(self.settings.still);
        sound::settle(self.settings.sounds);
        popup::count_down(self.settings.count_down);
    }

    /// A section with its title, which scrolls if it's ever too tall.
    fn section(&mut self, ui: &mut egui::Ui, title: &str, add: impl FnOnce(&mut Self, &mut egui::Ui)) {
        pane_title(ui, title, "");
        ui.spacing_mut().item_spacing.y = 0.0;
        self.scrolling(ui, title, add);
    }

    /// The rest of a page, scrolling if it has to. Its bar is in the margin beside it, so it's never on top of a switch.
    pub fn scrolling(&mut self, ui: &mut egui::Ui, title: &str, add: impl FnOnce(&mut Self, &mut egui::Ui)) {
        const MARGIN: f32 = 14.0;
        let mut room = ui.available_rect_before_wrap();
        room.max.x += MARGIN;
        let wide = room.width() - MARGIN;
        ui.scope_builder(egui::UiBuilder::new().max_rect(room), |ui| {
            let bar = room.with_max_y(room.max.y - 12.0);
            egui::ScrollArea::vertical().id_salt(title).auto_shrink(false).max_height(room.height()).scroll_bar_rect(bar).show(ui, |ui| {
                ui.set_max_width(wide);
                add(self, ui);
                ui.add_space(18.0);
            });
        });
    }

    pub fn general(&mut self, ui: &mut egui::Ui) {
        self.section(ui, "General", |app, ui| {
            card(ui, |ui| {
                if platform::CAN_REMEMBER {
                    let on = platform::starts_with_windows();
                    if entry(ui, "Start with Windows", "", End::Switch(on)).clicked
                        && let Err(why) = platform::set_starts_with_windows(!on)
                    {
                        app.complain(why);
                    }
                    rule(ui);
                }
                let offered: Vec<Shortcut> = Shortcut::ALL.into_iter().filter(|s| s.is_usual() || app.settings.advanced || *s == app.settings.shortcut).collect();
                let keys: Vec<&[&str]> = offered.iter().map(|s| s.keys()).collect();
                let at = offered.iter().position(|s| *s == app.settings.shortcut).unwrap_or(0);
                if let Some(to) = entry(ui, "Open from anywhere", "", End::KeyMenu(&keys, at)).chosen {
                    app.choose_shortcut(offered[to]);
                }
            });
            app.come_and_go(ui, "taken", !platform::shortcut_works(), |_, ui| {
                remark(ui, &format!("Another program is using these keys, so they won't open {NAME}. Choose others, or close that program."));
            });
            gap(ui);

            const AFTERS: [After; 3] = [After::Close, After::Code, After::Stay];
            let at = AFTERS.iter().position(|a| *a == app.settings.after).unwrap_or(0);
            card(ui, |ui| {
                if let Some(to) = entry(ui, "After copying", "", End::Choice(&["Close", "Show the code", "Stay open"], at)).chosen {
                    app.settings.after = AFTERS[to];
                    app.save_settings();
                }
            });
            remark(ui, match app.settings.after {
                After::Close => "The popup closes, so you can paste straight away.",
                After::Code => "After a password, the popup waits with the code that goes with it. Otherwise it closes.",
                After::Stay => "The popup stays until you click somewhere else.",
            });
            gap(ui);

            card(ui, |ui| {
                let on = !app.settings.still;
                if entry(ui, "Animations", "", End::Switch(on)).clicked {
                    app.settings.still = on;
                    app.settle();
                    app.save_settings();
                }
                rule(ui);
                let on = app.settings.sounds;
                if entry(ui, "Sounds", "", End::Switch(on)).clicked {
                    app.settings.sounds = !on;
                    app.settle();
                    app.save_settings();
                    // So it's clear at once what they're like.
                    sound::play(Sound::Open);
                }
            });
            app.come_and_go(ui, "calm", !app.settings.still && platform::wants_calm(), |_, ui| {
                remark(ui, "Windows has its animations turned off, so there are none here either.");
            });
            gap(ui);

            card(ui, |ui| {
                let on = app.settings.advanced;
                if entry(ui, "Advanced options", "", End::Switch(on)).clicked {
                    app.settings.advanced = !on;
                    app.save_settings();
                }
                app.come_and_go(ui, "folder", on, |app, ui| {
                    rule(ui);
                    if entry(ui, "Where everything is kept", "", End::Button("Show")).clicked {
                        platform::show_folder(&app.folder);
                    }
                });
            });
            remark(ui, "Steam accounts, unusual kinds of codes, and finer choices of times and keys.");
        });
    }

    /// Something in a section that's only there some of the time. It's there at once when the section opens.
    pub fn come_and_go(&mut self, ui: &mut egui::Ui, name: &str, on: bool, add: impl FnOnce(&mut Self, &mut egui::Ui)) {
        let id = egui::Id::unique((name, self.stage.visit));
        motion::appear(ui, id, on, |ui| add(self, ui));
    }

    fn choose_shortcut(&mut self, to: Shortcut) {
        if platform::set_shortcut(to) {
            self.settings.shortcut = to;
            self.save_settings();
            return;
        }
        let still = if self.settings.shortcut == Shortcut::Off { "It's still off.".into() } else { format!("It's still {}.", spoken(self.settings.shortcut)) };
        self.complain(format!("Another program already uses {}. {still}", spoken(to)));
    }

    pub fn popup_section(&mut self, ui: &mut egui::Ui) {
        self.section(ui, "Popup", |app, ui| {
            app.preview(ui);
            gap(ui);

            caption(ui, "List");
            card(ui, |ui| {
                const COUNTS: [usize; 5] = [3, 4, 5, 6, 8];
                // One from before that isn't offered any more shows as the nearest that is.
                let at = (0..COUNTS.len()).min_by_key(|i| COUNTS[*i].abs_diff(app.settings.first_look)).unwrap_or(0);
                if let Some(to) = entry(ui, "Rows", "", End::Choice(&["3", "4", "5", "6", "8"], at)).chosen {
                    app.settings.first_look = COUNTS[to];
                    app.save_settings();
                }
                rule(ui);
                const ORDERS: [Order; 2] = [Order::Used, Order::Name];
                let at = ORDERS.iter().position(|o| *o == app.settings.order).unwrap_or(0);
                if let Some(to) = entry(ui, "First in the list", "", End::Choice(&["Most used", "A to Z"], at)).chosen {
                    app.settings.order = ORDERS[to];
                    app.save_settings();
                    app.rebuild();
                }
            });
            gap(ui);

            caption(ui, "Logins");
            card(ui, |ui| {
                let on = !app.settings.whole_addresses;
                if entry(ui, "Shorten Gmail addresses", "", End::Switch(on)).clicked {
                    app.settings.whole_addresses = on;
                    app.save_settings();
                }
                rule(ui);
                let on = app.settings.hide_codes;
                if entry(ui, "Hide codes until you point at them", "", End::Switch(on)).clicked {
                    app.settings.hide_codes = !on;
                    app.save_settings();
                }
                rule(ui);
                let on = app.settings.count_down;
                if entry(ui, "Show how long a code has left", "", End::Switch(on)).clicked {
                    app.settings.count_down = !on;
                    app.settle();
                    app.save_settings();
                }
            });
        });
    }

    pub fn security(&mut self, ui: &mut egui::Ui) {
        self.section(ui, "Security", |app, ui| {
            card(ui, |ui| {
                if entry(ui, "Master password", "", End::Button("Change")).clicked {
                    app.go(Page::ChangePassword);
                }
                rule(ui);
                if let Some(to) = time(ui, "Lock when unused for", if app.settings.advanced { &[1, 2, 5, 10, 15, 20, 30, 45, 60] } else { &[5, 15, 30, 60] }, app.settings.lock_after.max(1), minutes) {
                    app.settings.lock_after = to;
                    app.save_settings();
                }
                // It's never out of sight while it's off.
                let on = app.settings.with_windows;
                app.come_and_go(ui, "with windows", app.settings.advanced || !on, |app, ui| {
                    rule(ui);
                    if entry(ui, "Lock when Windows locks or sleeps", "", End::Switch(on)).clicked {
                        app.settings.with_windows = !on;
                        app.save_settings();
                    }
                });
                if platform::CAN_REMEMBER {
                    rule(ui);
                    if entry(ui, "Keep codes unlocked on this PC", "", End::Switch(app.remember)).clicked {
                        app.remember = !app.remember;
                        if let Err(why) = app.set_remembered(app.remember) {
                            app.remember = !app.remember;
                            app.complain(why);
                        }
                    }
                }
                rule(ui);
                if entry(ui, "Lock everything now", "", End::Button("Lock")).clicked {
                    app.lock_now();
                }
            });
            app.come_and_go(ui, "remembered", app.remember, |_, ui| remark(ui, "Codes show without your password. Saved passwords always need it."));
            if app.moved {
                return;
            }
            gap(ui);

            caption(ui, "Privacy");
            card(ui, |ui| {
                if let Some(to) = time(ui, "Clear what was copied after", if app.settings.advanced { &[5, 10, 15, 20, 30, 45, 60] } else { &[10, 30, 60] }, app.settings.clear_after, seconds) {
                    app.settings.clear_after = to;
                    app.save_settings();
                }
                if platform::CAN_REMEMBER {
                    rule(ui);
                    let on = app.settings.unseen;
                    if entry(ui, "Hide from screen sharing and screenshots", "", End::Switch(on)).clicked {
                        if app.window.hide_from_capture(!on) {
                            app.settings.unseen = !on;
                            app.save_settings();
                        } else {
                            app.complain("Windows refused that.");
                        }
                    }
                }
            });
            app.checkup(ui);
        });
    }

    fn lock_now(&mut self) {
        // Otherwise closing and reopening it would be enough to get back in.
        let forgotten = self.set_remembered(false);
        self.lock_up(true);
        sound::play(Sound::Lock);
        self.leave();
        // Where it's still seen the next time this opens.
        if let Err(why) = forgotten {
            self.problem = format!("The key to your codes is still on this PC, so they may open by themselves after a restart: {why}");
        }
    }

    pub fn about(&mut self, ui: &mut egui::Ui) {
        self.section(ui, "About", |app, ui| {
            let (spot, _) = ui.allocate_exact_size(vec2(ui.available_width(), 146.0), Sense::hover());
            if let Some(picture) = app.own_picture(ui.ctx()) {
                let icon = Rect::from_center_size(pos2(spot.center().x, spot.min.y + 38.0), Vec2::splat(72.0));
                ui.painter().image(picture.id(), icon, Rect::from_min_max(pos2(0.0, 0.0), pos2(1.0, 1.0)), Color32::WHITE);
            }
            ui.painter().text(pos2(spot.center().x, spot.min.y + 94.0), Align2::CENTER_CENTER, NAME, bold(20.0), look().text);
            ui.painter().text(pos2(spot.center().x, spot.min.y + 118.0), Align2::CENTER_CENTER, format!("Version {}", env!("CARGO_PKG_VERSION")), medium(13.0), look().quiet);

            caption(ui, "Keys in the popup");
            card(ui, |ui| {
                entry(ui, "Copy the password", "", End::Keys(&["Enter"]));
                rule(ui);
                entry(ui, "Copy the code", "", End::Keys(&["Shift", "Enter"]));
                rule(ui);
                entry(ui, "Copy the username", "", End::Keys(&["Ctrl", "Enter"]));
                rule(ui);
                entry(ui, "The rest, or right-click it", "", End::Keys(&["→"]));
                rule(ui);
                entry(ui, "Only codes, only passwords, everything", "", End::Keys(&["Tab"]));
            });
            gap(ui);

            card(ui, |ui| {
                entry(ui, "Never goes online", "", End::Text("Everything stays on this PC, encrypted"));
            });
            remark(ui, "The logos come from Dashboard Icons, SVG Logos and Simple Icons, and belong to their companies.");
        });
    }

    fn own_picture(&mut self, ctx: &egui::Context) -> Option<egui::TextureHandle> {
        if !self.pictures.contains_key(&OWN_PICTURE) {
            let picture = image::load_from_memory(include_bytes!("../../assets/icon.png")).ok()?.to_rgba8();
            let size = [picture.width() as usize, picture.height() as usize];
            let options = egui::TextureOptions::LINEAR.with_mipmap_mode(Some(egui::TextureFilter::Linear));
            self.pictures.insert(OWN_PICTURE, ctx.load_texture("own picture", egui::ColorImage::from_rgba_unmultiplied(size, &picture), options));
        }
        self.pictures.get(&OWN_PICTURE).cloned()
    }
}

/// A setting that's a length of time. One that was set by hand in the file is offered as well.
fn time(ui: &mut egui::Ui, text: &str, offered: &[u64], now: u64, say: fn(u64) -> String) -> Option<u64> {
    let mut times = offered.to_vec();
    if let Err(place) = times.binary_search(&now) {
        times.insert(place, now);
    }
    let names: Vec<String> = times.iter().map(|t| say(*t)).collect();
    let names: Vec<&str> = names.iter().map(String::as_str).collect();
    let at = times.iter().position(|t| *t == now)?;
    entry(ui, text, "", End::Menu(&names, at)).chosen.map(|to| times[to])
}

fn count(many: u64, what: &str) -> String {
    format!("{many} {what}{}", if many == 1 { "" } else { "s" })
}

pub fn minutes(many: u64) -> String {
    if many >= 60 && many.is_multiple_of(60) { count(many / 60, "hour") } else { count(many, "minute") }
}

fn seconds(many: u64) -> String {
    if many >= 60 && many.is_multiple_of(60) { minutes(many / 60) } else { count(many, "second") }
}

/// "Ctrl + Alt + 2"
fn spoken(shortcut: Shortcut) -> String {
    shortcut.keys().join(" + ")
}
