//! Passwords that would be better changed: used in more than one place, or short. All of it is worked out here.

use super::{settings::*, *};
use std::collections::BTreeMap;

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Kind {
    Reused,
    Short,
}

/// Fewer letters than this can be guessed by trying.
const SHORT: usize = 10;

/// The logins that share a password, those with the most first, and the short ones, by where they are.
fn reused(logins: &[Login]) -> Vec<Vec<usize>> {
    let mut same: BTreeMap<&str, Vec<usize>> = BTreeMap::new();
    for (at, login) in logins.iter().enumerate().filter(|(_, l)| !l.password.is_empty()) {
        same.entry(&login.password).or_default().push(at);
    }
    let mut same: Vec<Vec<usize>> = same.into_values().filter(|all| all.len() > 1).collect();
    same.sort_by_key(|all| (std::cmp::Reverse(all.len()), all[0]));
    same
}

fn short(logins: &[Login]) -> Vec<usize> {
    let few = |login: &Login| !login.password.is_empty() && login.password.chars().take(SHORT).count() < SHORT;
    (0..logins.len()).filter(|at| few(&logins[*at])).collect()
}

impl App {
    /// The last card of the security section.
    pub fn checkup(&mut self, ui: &mut egui::Ui) {
        if !self.has_passwords() {
            return;
        }
        gap(ui);
        caption(ui, "Your passwords");
        let mut open = None;
        card(ui, |ui| {
            if self.passwords.is_none() {
                if entry(ui, "Unlock them to see which to change", "", End::Button("Unlock")).clicked {
                    self.go(Page::Unlock);
                }
                return;
            }
            let many: usize = reused(self.logins()).iter().map(Vec::len).sum();
            if line_for(ui, "Used more than once", many) {
                open = Some(Kind::Reused);
            }
            rule(ui);
            if line_for(ui, &format!("Shorter than {SHORT} characters"), short(self.logins()).len()) {
                open = Some(Kind::Short);
            }
        });
        remark(ui, "Checked on this PC. Nothing is sent anywhere.");
        if let Some(kind) = open {
            self.go(Page::Checkup(kind));
        }
    }

    pub fn checkup_page(&mut self, ui: &mut egui::Ui, kind: Kind) {
        let title = match kind {
            Kind::Reused => "Used more than once",
            Kind::Short => "Short passwords",
        };
        if sub_title(ui, title) || self.passwords.is_none() {
            self.back();
            return;
        }
        let sets = match kind {
            Kind::Reused => reused(self.logins()),
            Kind::Short => vec![short(self.logins())],
        };
        ui.spacing_mut().item_spacing.y = 0.0;
        if sets.iter().all(Vec::is_empty) {
            card(ui, |ui| entry(ui, "All sorted", "", End::Nothing));
            return;
        }
        let why = match kind {
            Kind::Reused => "If one of these sites leaks it, the others are open too.",
            Kind::Short => "Quick to guess. The round arrow makes a long one.",
        };
        settings::about(ui, why);
        // Where each login is in the list, which knows its logo and the rest of it.
        let places: HashMap<usize, usize> = self.rows.iter().enumerate().filter_map(|(at, row)| Some((row.login?, at))).collect();
        let mut picked = None;
        self.scrolling(ui, title, |app, ui| {
            for (i, set) in sets.iter().enumerate() {
                if i > 0 {
                    gap(ui);
                }
                if kind == Kind::Reused {
                    caption(ui, &format!("{} with the same password", set.len()));
                }
                let mut set: Vec<usize> = set.iter().filter_map(|login| places.get(login)).copied().collect();
                set.sort_by_cached_key(|at| (app.rows[*at].name.to_lowercase(), app.rows[*at].user.to_lowercase()));
                card(ui, |ui| {
                    for (i, at) in set.into_iter().enumerate() {
                        if app.login_line(ui, at, i > 0) {
                            picked = Some(at);
                        }
                    }
                });
            }
        });
        if let Some(at) = picked {
            let row = self.rows[at].clone();
            self.edit_row(&row);
            // Changed or not, it's this list that's next.
            self.trail.push(Stop::Checkup(kind));
        }
    }

    /// One login to click on. True when it is.
    fn login_line(&mut self, ui: &mut egui::Ui, at: usize, ruled: bool) -> bool {
        let (rect, answer) = ui.allocate_exact_size(vec2(ui.available_width(), LINE), Sense::click());
        let row = self.rows[at].clone();
        answer.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, format!("{} {}", row.name, row.user)));
        if !ui.is_rect_visible(rect) {
            return answer.clicked();
        }
        hover(ui, rect, &answer);
        if ruled {
            hair(ui.painter(), rect.min.x + 52.0, rect.max.x, rect.min.y);
        }
        let picture = row.icon.and_then(|icon| self.picture(ui.ctx(), icon));
        logo(ui.painter(), Rect::from_center_size(pos2(rect.min.x + 27.0, rect.center().y), Vec2::splat(24.0)), picture.as_ref(), &row.name);
        let (start, wide) = (rect.min.x + 52.0, rect.width() - 98.0);
        if row.user.is_empty() {
            line(ui.painter(), pos2(start, rect.center().y - 9.0), wide, &row.name, bold(14.0), look().text);
        } else {
            line(ui.painter(), pos2(start, rect.min.y + 6.0), wide, &row.name, bold(14.0), look().text);
            line(ui.painter(), pos2(start, rect.min.y + 24.0), wide, self.under(&row), medium(12.0), look().quiet);
        }
        glyph(ui.painter(), Glyph::Right, Rect::from_center_size(pos2(rect.max.x - 19.0, rect.center().y), Vec2::splat(13.0)), look().quiet);
        answer.clicked()
    }
}

fn line_for(ui: &mut egui::Ui, text: &str, many: usize) -> bool {
    if many == 0 { entry(ui, text, "", End::Text("None")).clicked } else { entry(ui, text, "", End::Into(&many.to_string())).clicked }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_what_to_change() {
        let logins: Vec<Login> = ["same password", "", "short", "same password", "", "nine char", "ten chars!", "short"].iter().map(|p| Login { password: Zeroizing::new((*p).into()), ..Default::default() }).collect();
        assert_eq!(reused(&logins), [vec![0, 3], vec![2, 7]]);
        // Counted in letters, not bytes.
        assert_eq!(short(&logins), [2, 5, 7]);
        assert_eq!(short(&[Login { password: Zeroizing::new("ééééééééé".into()), ..Default::default() }]), [0]);
    }
}
