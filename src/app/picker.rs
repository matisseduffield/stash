//! The menu to pick an icon from: a few plain ones in any colour, and every logo there is.

use super::{look::{self, BLUE}, motion, settings::{glyph, tone}, *};
use egui::{Id, Pos2, Response};
use stash::{groups::COLOURS, signs};

const WIDE: f32 = 386.0;
const PAD: f32 = 12.0;
const ACROSS: usize = 9;
const CELL: f32 = (WIDE - 2.0 * PAD) / ACROSS as f32;
const TITLE: f32 = 32.0;
/// Pictures are unpacked as they come into view, but no more than this many at a time, so scrolling stays smooth.
const AT_ONCE: usize = 28;

/// The logos most people have something for. They come first, after the ones in use here.
const COMMON: [&str; 44] = [
    "google", "gmail", "youtube", "apple", "microsoft", "outlook", "amazon", "facebook", "instagram", "whatsapp", "tiktok", "x", "reddit", "discord", "telegram", "snapchat",
    "linkedin", "pinterest", "twitch", "steam", "epicgames", "playstation", "xbox", "nintendo", "roblox", "netflix", "spotify", "disneyplus", "paypal", "ebay", "uber", "airbnb",
    "github", "gitlab", "cloudflare", "dropbox", "notion", "slack", "zoom", "adobe", "canva", "openai", "claude", "proton",
];

pub struct Picker {
    query: String,
    /// What was looked for last, and what that gave.
    asked: Option<String>,
    plain: Vec<usize>,
    logos: Vec<u16>,
    /// Which colour the plain ones are shown in, or each in its own.
    colour: Option<usize>,
    /// Which one the arrow keys have got to, counted through the plain ones and then the logos.
    at: Option<usize>,
    /// When it was opened. Each time starts at the top.
    opened: u64,
    /// How much room everything in it wants.
    tall: f32,
    /// Just opened, so the cursor goes to its box and what's behind it isn't pressed.
    fresh: bool,
}

impl App {
    /// The icon at the top of a form. Pressing it opens the menu, which hangs under it.
    pub fn icon_button(&mut self, ui: &mut egui::Ui, spot: Rect, auto: Option<u16>, chosen: &mut Option<String>, name: &str) {
        let icon = chosen.as_deref().and_then(icons::chosen).or(auto);
        let picture = icon.and_then(|icon| self.picture(ui.ctx(), icon));
        let answer = ui.interact(spot.expand(3.0), Id::unique("icon"), Sense::click()).on_hover_cursor(egui::CursorIcon::PointingHand);
        answer.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, "Change the icon"));
        let over = motion::turn(ui.ctx(), answer.id.with("over"), answer.hovered() || answer.has_focus() || self.picker.is_some(), motion::QUICK);
        let down = motion::turn(ui.ctx(), answer.id.with("down"), answer.is_pointer_button_down_on(), 0.08);
        let here = look::arrive(ui.ctx(), "logo", icon);
        let mut painter = ui.painter().clone();
        painter.multiply_opacity(here);
        let shown = Rect::from_center_size(spot.center(), spot.size() * (0.86 + 0.14 * here) - Vec2::splat(2.0 * down));
        if picture.is_none() && name.trim().is_empty() {
            look::no_picture(&painter, shown, look().quiet.lerp_to_gamma(look().text, over));
        } else {
            look::big_logo(&painter, shown, picture.as_ref(), name);
        }
        // A small pencil says it can be changed.
        let mark = spot.max - Vec2::splat(3.0);
        ui.painter().circle_filled(mark, 10.5, look().panel);
        ui.painter().circle_filled(mark, 8.5, look().panel.lerp_to_gamma(Color32::WHITE, 0.17).lerp_to_gamma(BLUE, over));
        look::pencil(ui.painter(), mark, look().text);
        ring(ui, spot.expand(4.0), &answer);

        if answer.clicked() {
            self.picker = if self.picker.is_some() { None } else { Some(Picker { query: String::new(), asked: None, plain: Vec::new(), logos: Vec::new(), colour: None, at: None, opened: ui.ctx().cumulative_frame_nr(), tall: f32::MAX, fresh: true }) };
            motion::put(ui.ctx(), Id::unique("picker comes"), 0.0);
        }
        self.pick_icon(ui, spot, icon, chosen);
    }

    fn pick_icon(&mut self, ui: &egui::Ui, under: Rect, now: Option<u16>, chosen: &mut Option<String>) {
        let Some(mut menu) = self.picker.take() else { return };
        let window = ui.ctx().content_rect();
        let top = under.max.y + 14.0;
        // Only as tall as it has to be, when there's little left to pick from.
        let most = (window.max.y - top - 14.0).clamp(140.0, 430.0);
        let id = Id::unique("picker tall");
        if menu.fresh {
            motion::put(ui.ctx(), id, most);
        }
        let size = vec2(WIDE, motion::near(ui.ctx(), motion::follow(ui.ctx(), id, menu.tall.clamp(140.0, most), motion::QUICK)));
        let left = (under.min.x - 6.0).min(window.max.x - WIDE - 14.0);
        let come = motion::follow(ui.ctx(), Id::unique("picker comes"), 1.0, motion::QUICK);
        let at = pos2(left, motion::near(ui.ctx(), top - 8.0 * (1.0 - come)));
        let mut taken = None;
        // Whatever is behind the menu isn't pressed by the click that closes it.
        let behind = egui::Area::new(Id::unique("behind the picker")).order(egui::Order::Middle).fixed_pos(window.min).constrain(false).fade_in(false).show(ui.ctx(), |ui| ui.allocate_exact_size(window.size(), Sense::click()).1).inner;
        egui::Area::new(Id::unique("picker")).order(egui::Order::Foreground).fixed_pos(at).constrain(false).fade_in(false).show(ui.ctx(), |ui| {
            let (rect, _) = ui.allocate_exact_size(size, Sense::click());
            ui.set_opacity(come);
            // A small tip points at what it's about.
            let tip = pos2(under.center().x, rect.min.y);
            let fill = Color32::from_rgb(0x26, 0x29, 0x2C);
            let edge = Stroke::new(1.0, Color32::from_white_alpha(26));
            ui.painter().add(egui::Shadow { offset: [0, 10], blur: 30, spread: 0, color: Color32::from_black_alpha(140) }.as_shape(rect, CornerRadius::same(14)));
            ui.painter().rect(rect, CornerRadius::same(14), fill, edge, egui::StrokeKind::Inside);
            ui.painter().add(egui::Shape::convex_polygon(vec![tip + vec2(-8.0, 1.0), tip + vec2(0.0, -7.0), tip + vec2(8.0, 1.0)], fill, Stroke::NONE));
            ui.painter().line(vec![tip + vec2(-8.0, 0.5), tip + vec2(0.0, -7.0), tip + vec2(8.0, 0.5)], edge);
            taken = self.pages_of_icons(ui, rect, &mut menu, now, chosen.is_some());
        });
        let away = behind.clicked();
        match taken {
            Some(to) => *chosen = to.map(icons::kept_as),
            None if !away => {
                self.picker = Some(menu);
                return;
            }
            None => {}
        }
        self.shut_picker();
    }

    /// Closes the menu. True if it was open.
    pub fn shut_picker(&mut self) -> bool {
        // Thousands may have been looked at. Those in use are unpacked again as they're needed.
        if self.pictures.len() > 600 {
            self.pictures.clear();
        }
        self.picker.take().is_some()
    }

    /// The box to look with and everything under it. Gives what was picked: an icon, or nothing for the one that comes by itself.
    fn pages_of_icons(&mut self, ui: &mut egui::Ui, rect: Rect, menu: &mut Picker, now: Option<u16>, picked: bool) -> Option<Option<u16>> {
        let mut taken = None;
        let y = rect.min.y + PAD + 16.0;
        let (_, edge) = {
            let (answer, edge) = look::chip(ui, pos2(rect.max.x - PAD, y), "Automatic", false, picked);
            if answer.on_hover_text("The logo that goes with the name").clicked() {
                taken = Some(None);
            }
            ((), edge)
        };
        let find = Rect::from_min_max(pos2(rect.min.x + PAD, y - 16.0), pos2(edge - 8.0, y + 16.0));
        ui.painter().rect_filled(find, CornerRadius::same(9), Color32::from_white_alpha(18));
        glyph(ui.painter(), Glyph::Find, Rect::from_center_size(pos2(find.min.x + 16.0, y), Vec2::splat(13.0)), look().quiet);
        let hint = RichText::new("Search icons").font(medium(13.5)).color(look().quiet);
        let id = Id::unique("find an icon");
        let inside = Rect::from_min_max(pos2(find.min.x + 29.0, find.min.y), find.max - vec2(8.0, 0.0));
        let typed = ui.put(inside, egui::TextEdit::singleline(&mut menu.query).id(id).frame(egui::Frame::NONE).font(medium(13.5)).hint_text(hint).align(Align2::LEFT_CENTER));
        // Pressing a colour takes the cursor out of it, and whatever is typed is always for looking something up.
        if std::mem::take(&mut menu.fresh) || ui.memory(|m| m.focused().is_none()) {
            ui.memory_mut(|m| m.request_focus(id));
        }
        let text = menu.query.trim().to_lowercase();
        if menu.asked.as_ref() != Some(&text) {
            (menu.plain, menu.logos) = if text.is_empty() { ((0..signs::MANY).collect(), self.every_logo()) } else { (signs::search(&text), icons::search(&text)) };
            menu.asked = Some(text.clone());
            menu.at = None;
        }
        // The keys stay in here: the arrows go through what's under the box, and Tab doesn't lead out of it.
        ui.memory_mut(|m| m.set_focus_lock_filter(id, egui::EventFilter { tab: true, vertical_arrows: true, horizontal_arrows: true, escape: false }));
        let total = menu.plain.len() + menu.logos.len();
        // Where each row starts, as the logos start a new one after the plain ones.
        let gap = menu.plain.len().next_multiple_of(ACROSS) - menu.plain.len();
        let place = |at: usize| if at < menu.plain.len() { at } else { at + gap };
        let mut to = menu.at.map(place);
        let pressed = |key| ui.input_mut(|i| i.count_and_consume_key(Modifiers::NONE, key));
        let (down, up) = (pressed(Key::ArrowDown), pressed(Key::ArrowUp));
        if down > 0 {
            to = Some(to.map_or(0, |at| at + ACROSS * down));
        }
        to = if up > 0 { to.and_then(|at| at.checked_sub(ACROSS * up)) } else { to };
        if let Some(at) = &mut to {
            *at = (*at + pressed(Key::ArrowRight)).saturating_sub(pressed(Key::ArrowLeft));
        }
        let to = to.filter(|_| total > 0).map(|at| if at < menu.plain.len() { at } else { at.max(menu.plain.len() + gap) - gap }.min(total - 1));
        let follow = to.is_some() && to != menu.at;
        menu.at = to;
        let picked_colour = menu.colour;
        let shade = |which: usize| picked_colour.unwrap_or_else(|| signs::about(which).map_or(0, |(_, own)| own));

        let space = Rect::from_min_max(pos2(rect.min.x + PAD, y + 24.0), rect.max - vec2(PAD, 1.0));
        // The bar has the margin beside them.
        let mut inner = ui.new_child(egui::UiBuilder::new().max_rect(space.with_max_x(space.max.x + PAD - 3.0)).id_salt(("icons", &text, menu.opened)));
        inner.set_clip_rect(space.expand2(vec2(PAD - 1.0, 0.0)));
        let bar = space.with_max_x(space.max.x + PAD - 3.0).shrink2(vec2(0.0, 8.0));
        egui::ScrollArea::vertical().auto_shrink(false).max_height(space.height()).scroll_bar_rect(bar).show_viewport(&mut inner, |ui, view| {
            let start = ui.max_rect().min;
            let rows = |many: usize| many.div_ceil(ACROSS) as f32 * CELL;
            let logos_at = if menu.plain.is_empty() { 0.0 } else { TITLE + rows(menu.plain.len()) + 6.0 };
            let tall = logos_at + TITLE + rows(menu.logos.len()) + 10.0;
            ui.set_height(tall);
            menu.tall = tall + space.min.y - rect.min.y + 4.0;
            if let Some(at) = menu.at.filter(|_| follow) {
                let (i, from) = if at < menu.plain.len() { (at, TITLE) } else { (at - menu.plain.len(), logos_at + TITLE) };
                let spot = Rect::from_min_size(start + vec2((i % ACROSS) as f32 * CELL, from + (i / ACROSS) as f32 * CELL), Vec2::splat(CELL));
                ui.scroll_to_rect(spot.expand2(vec2(0.0, if i < ACROSS { TITLE } else { 6.0 })), None);
            }
            if !menu.plain.is_empty() {
                title(ui, start, "Simple");
                for i in 0..COLOURS.len() {
                    if dot(ui, pos2(space.max.x - 9.0 - 21.0 * (COLOURS.len() - 1 - i) as f32, start.y + TITLE / 2.0), i, menu.colour == Some(i)) {
                        // Pressed again, each has its own once more.
                        menu.colour = (menu.colour != Some(i)).then_some(i);
                    }
                }
            }
            let mut left = AT_ONCE;
            let mut one = |app: &mut Self, ui: &egui::Ui, i: usize, from: f32, icon: u16, on: bool| {
                let cell = Rect::from_min_size(start + vec2((i % ACROSS) as f32 * CELL, from + (i / ACROSS) as f32 * CELL), Vec2::splat(CELL));
                if cell.max.y - start.y < view.min.y || cell.min.y - start.y > view.max.y {
                    return;
                }
                let ready = app.pictures.contains_key(&icon);
                if !ready && left == 0 {
                    ui.painter().rect_filled(cell.shrink(8.0), CornerRadius::same(7), Color32::from_white_alpha(10));
                    ui.ctx().request_repaint();
                    return;
                }
                left -= usize::from(!ready);
                if app.icon_cell(ui, cell, icon, now == Some(icon), on) {
                    taken = Some(Some(icon));
                }
            };
            for (i, &which) in menu.plain.iter().enumerate() {
                one(self, ui, i, TITLE, icons::plain(which, shade(which)), menu.at == Some(i));
            }
            let first = ((view.min.y - logos_at - TITLE) / CELL).max(0.0) as usize * ACROSS;
            let last = (((view.max.y - logos_at - TITLE) / CELL).max(0.0) as usize + 1) * ACROSS;
            for i in first..last.min(menu.logos.len()) {
                one(self, ui, i, logos_at + TITLE, menu.logos[i], menu.at == Some(menu.plain.len() + i));
            }
            let above = start + vec2(0.0, logos_at);
            title(ui, above, if menu.logos.is_empty() { "No logo by that name" } else { "Logos" });
            if !menu.logos.is_empty() {
                ui.painter().text(pos2(space.max.x - 3.0, above.y + TITLE / 2.0), Align2::RIGHT_CENTER, menu.logos.len(), medium(12.0), look::FAINT);
            }
        });
        // Enter takes the one the arrows got to, or else what fits best. The box has let go of the keys by then.
        if typed.lost_focus() && ui.input_mut(|i| i.consume_key(Modifiers::NONE, Key::Enter)) {
            let plain = |at: usize| menu.plain.get(at).map(|&w| icons::plain(w, shade(w)));
            let best = || if text.is_empty() { None } else { menu.logos.first().copied().or_else(|| plain(0)) };
            taken = menu.at.map_or_else(best, |at| plain(at).or_else(|| menu.logos.get(at - menu.plain.len()).copied())).map(Some).or(taken);
        }
        taken
    }

    /// All of them: those in use here, then the ones most people know, then the rest by name.
    fn every_logo(&self) -> Vec<u16> {
        let used = self.rows.iter().filter_map(|r| r.icon).filter(|&icon| icons::is_plain(icon).is_none());
        let common = COMMON.iter().filter_map(|name| icons::chosen(name));
        let mut seen = std::collections::HashSet::new();
        used.chain(common).chain(0..icons::many() as u16).filter(|icon| seen.insert(*icon)).collect()
    }

    fn icon_cell(&mut self, ui: &egui::Ui, cell: Rect, icon: u16, now: bool, on: bool) -> bool {
        let answer = ui.interact(cell, Id::unique(("icon to pick", icon)), Sense::click());
        answer.widget_info(|| egui::WidgetInfo::selected(egui::Role::RadioButton, true, now, icons::label(icon)));
        let over = motion::turn(ui.ctx(), answer.id, answer.hovered() || answer.has_focus() || on, motion::QUICK);
        let back = cell.shrink(2.0);
        if now {
            ui.painter().rect(back, CornerRadius::same(10), BLUE.gamma_multiply(0.25), Stroke::new(1.6, BLUE), egui::StrokeKind::Inside);
        } else {
            ui.painter().rect_filled(back, CornerRadius::same(10), Color32::from_white_alpha((over * 24.0) as u8));
        }
        if on {
            ui.painter().rect_stroke(back, CornerRadius::same(10), Stroke::new(1.5, look().text), egui::StrokeKind::Inside);
        }
        if let Some(texture) = self.picture(ui.ctx(), icon) {
            let spot = Rect::from_center_size(cell.center(), Vec2::splat(25.0 + 2.0 * over));
            ui.painter().image(texture.id(), spot, Rect::from_min_max(pos2(0.0, 0.0), pos2(1.0, 1.0)), Color32::WHITE);
        }
        answer.on_hover_text(icons::label(icon)).clicked()
    }
}

fn ring(ui: &egui::Ui, spot: Rect, answer: &Response) {
    settings::ring(ui, spot, 15, answer, look().text);
}

fn title(ui: &egui::Ui, start: Pos2, text: &str) {
    ui.painter().text(start + vec2(3.0, TITLE / 2.0), Align2::LEFT_CENTER, text, bold(12.5), look().quiet);
}

/// One of the colours.
fn dot(ui: &egui::Ui, middle: Pos2, at: usize, on: bool) -> bool {
    let answer = ui.interact(Rect::from_center_size(middle, vec2(21.0, 24.0)), Id::unique(("icon colour", at)), Sense::click());
    answer.widget_info(|| egui::WidgetInfo::selected(egui::Role::RadioButton, true, on, format!("Colour {}", at + 1)));
    let on = motion::turn(ui.ctx(), answer.id.with("on"), on, motion::QUICK);
    let over = motion::turn(ui.ctx(), answer.id.with("over"), answer.hovered() || answer.has_focus(), motion::QUICK);
    ui.painter().circle_filled(middle, 5.6 + 0.9 * over * (1.0 - on), tone(COLOURS[at]));
    if on > 0.0 {
        ui.painter().circle_stroke(middle, 5.6 + 2.8 * on, Stroke::new(1.5, Color32::WHITE.gamma_multiply(on)));
    }
    answer.clicked()
}
