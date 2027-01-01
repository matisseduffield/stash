//! What a click on the icon with the other button shows.

use super::{
    settings::{ICON, lit, ring, sign, white},
    *,
};

/// How wide its window is, and the room around its rows.
pub const MENU: f32 = 184.0;
pub const EDGE: f32 = 6.0;
const OPTION: f32 = 32.0;
const BREAK: f32 = 11.0;

#[derive(Clone, Copy, PartialEq)]
enum Choice {
    Update,
    Lock,
    Settings,
    Quit,
}

impl App {
    /// Settings and Quit are always there, as in the other apps. What's above them is what someone may need in a hurry.
    pub fn menu_page(&mut self, ui: &mut egui::Ui) {
        self.moved = false;
        if ui.input_mut(|i| i.consume_key(Modifiers::NONE, Key::Escape)) {
            return self.leave();
        }
        let offer = notice::offer(&self.updates);
        let there = [(Choice::Update, offer.is_some()), (Choice::Lock, self.lock.is_some()), (Choice::Settings, true), (Choice::Quit, true)];
        let mut pressed = None;
        ui.spacing_mut().item_spacing.y = 0.0;
        for (choice, _) in there.into_iter().filter(|(_, there)| *there) {
            if choice == Choice::Quit {
                let (rect, _) = ui.allocate_exact_size(vec2(ui.available_width(), BREAK), Sense::hover());
                let dot = 1.0 / ui.ctx().pixels_per_point();
                let y = (rect.center().y / dot).floor() * dot + dot / 2.0;
                ui.painter().hline(rect.shrink2(vec2(10.0, 0.0)).x_range(), y, Stroke::new(dot, white(20.0)));
            }
            let (picture, words) = match choice {
                Choice::Update => (Glyph::Save, offer.as_deref().unwrap_or_default()),
                Choice::Lock => (Glyph::Lock, "Lock"),
                Choice::Settings => (Glyph::Sliders, "Settings"),
                Choice::Quit => (Glyph::Power, "Quit"),
            };
            let (rect, answer) = ui.allocate_exact_size(vec2(ui.available_width(), OPTION), Sense::click());
            answer.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, words));
            let lit = lit(ui, &answer);
            if lit > 0.0 {
                // It grows from the middle.
                let grown = Rect::from_center_size(rect.center(), rect.size() * vec2(0.9 + 0.1 * lit, 0.8 + 0.2 * lit));
                ui.painter().rect_filled(grown, CornerRadius::same(8), white(20.0 * lit));
            }
            ring(ui, rect, 8, &answer, look().text);
            let (at, ink) = (rect.left_center() + vec2(18.0, 0.0), ICON.lerp_to_gamma(look().text, lit));
            if choice == Choice::Settings {
                sliders(ui.painter(), at, ink);
            } else {
                sign(ui.painter(), at, 16.0, picture, ink);
            }
            ui.painter().text(rect.left_center() + vec2(36.0, 0.0), Align2::LEFT_CENTER, words, medium(13.0), look().text);
            if choice == Choice::Update {
                ui.painter().circle_filled(rect.right_center() - vec2(14.0, 0.0), 3.5, look::BLUE);
            }
            if answer.clicked() {
                pressed = Some(choice);
            }
        }
        match pressed {
            None => {}
            Some(Choice::Update) => {
                self.updates.get();
                self.show_page(Page::News);
            }
            Some(Choice::Lock) => self.lock_now(),
            Some(Choice::Settings) => self.to_settings(),
            Some(Choice::Quit) if self.would_lose() => {
                self.leave_menu();
                self.complain("Something in the settings isn't saved yet.");
            }
            Some(Choice::Quit) => self.quit(),
        }
    }

    /// On to the page that's under it.
    pub fn leave_menu(&mut self) {
        platform::left_menu();
        (self.menu, self.moved, self.fresh) = (false, true, true);
    }

    fn show_page(&mut self, page: Page) {
        platform::left_menu();
        self.go(page);
    }
}

/// The same as on the other apps' menus. The one in the settings has rings that touch when it's this small.
fn sliders(painter: &egui::Painter, at: egui::Pos2, ink: Color32) {
    for (y, x) in [(-3.2, 2.1), (3.2, -2.1)] {
        for (from, to) in [(-6.25, x - 2.0), (x + 2.0, 6.25)] {
            paint::line(painter, &[at + vec2(from, y), at + vec2(to, y)], false, 1.5, ink);
        }
        let mut round = paint::arc(at + vec2(x, y), 2.0, 0.0, 1.0);
        round.pop();
        paint::line(painter, &round, true, 1.5, ink);
    }
}
