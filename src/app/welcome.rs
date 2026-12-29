//! What the popup shows while there's nothing in it yet: the ways to begin.

use super::{
    settings::badge,
    tiles::{over, pressable},
    *,
};
use egui::Response;

/// Between the tiles.
const GAP: f32 = 8.0;
const WIDE: f32 = 64.0;
const SMALL: f32 = 92.0;
const BLUE: Color32 = Color32::from_rgb(71, 142, 247);
const TEAL: Color32 = Color32::from_rgb(14, 165, 181);
const ORANGE: Color32 = Color32::from_rgb(243, 156, 18);

fn arrow(ui: &egui::Ui, rect: Rect, answer: &Response) {
    let over = over(ui, answer);
    settings::glyph(ui.painter(), Glyph::Right, Rect::from_center_size(pos2(rect.max.x - 18.0 + over, rect.center().y), Vec2::splat(12.0)), look().quiet.lerp_to_gamma(look().text, over));
}

/// Its icon beside its two lines.
fn wide(ui: &egui::Ui, rect: Rect, icon: Glyph, colour: Color32, title: &str, about: &str) -> bool {
    let answer = pressable(ui, ui.painter(), rect, title, title, true);
    badge(ui.painter(), pos2(rect.min.x + 31.0, rect.center().y), 34.0, icon, colour);
    let left = rect.min.x + 60.0;
    line(ui.painter(), pos2(left, rect.center().y - 19.0), rect.max.x - left - 30.0, title, bold(14.5), look().text);
    line(ui.painter(), pos2(left, rect.center().y + 2.0), rect.max.x - left - 30.0, about, medium(12.5), look().quiet);
    arrow(ui, rect, &answer);
    answer.clicked()
}

/// Its icon above them.
fn small(ui: &egui::Ui, rect: Rect, icon: Glyph, colour: Color32, title: &str, about: &str) -> bool {
    let answer = pressable(ui, ui.painter(), rect, title, title, true);
    let at = rect.min + vec2(14.0, 14.0);
    badge(ui.painter(), at + vec2(13.0, 13.0), 26.0, icon, colour);
    line(ui.painter(), at + vec2(0.0, 35.0), rect.width() - 20.0, title, bold(13.5), look().text);
    line(ui.painter(), at + vec2(0.0, 54.0), rect.width() - 20.0, about, medium(12.0), look().quiet);
    answer.clicked()
}

impl App {
    pub fn welcome(&mut self, ui: &mut egui::Ui) {
        ui.add_space(4.0);
        let half = (ui.available_width() - GAP) / 2.0;
        let (rect, _) = ui.allocate_exact_size(vec2(ui.available_width(), WIDE + GAP + SMALL), Sense::hover());
        let below = |n: f32| Rect::from_min_size(rect.min + vec2(n * (half + GAP), WIDE + GAP), vec2(half, SMALL));
        let password = wide(ui, rect.with_max_y(rect.min.y + WIDE), Glyph::Key, BLUE, "Add a password", "Type one, or have one made");
        let import = small(ui, below(0.0), Glyph::Save, TEAL, "Import", "From another app");
        let code = small(ui, below(1.0), Glyph::Clock, ORANGE, "Add a code", "Two-step sign-in");
        ui.add_space(2.0);
        if password {
            self.open_settings(Section::Passwords);
            if matches!(self.page, Page::Settings) {
                self.new_entry();
            }
        } else if import {
            self.open_settings(Section::Import);
        } else if code {
            self.open_settings(Section::Codes);
            if matches!(self.page, Page::Settings) {
                self.new_code(None);
            }
        }
    }
}
