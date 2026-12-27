//! What the popup's list looks like and how it moves. What it does is next door, in app.rs.

use super::{settings::glyph, *};

/// The two buttons under the search box. Pressing the one that's lit shows everything again.
const FILTERS: [(Tab, &str, Glyph, Color32); 2] =
    [(Tab::Codes, "Codes", Glyph::Clock, Color32::from_rgb(0xF5, 0x9E, 0x3B)), (Tab::Passwords, "Passwords", Glyph::Key, Color32::from_rgb(0x4B, 0x95, 0xF5))];
pub const COPIED: Color32 = Color32::from_rgb(0x7F, 0xDC, 0xA0);
/// How long the rows take to come in after the popup opens, and when that can first be seen.
const ARRIVE: f32 = 0.18;
const UNSEEN: Duration = Duration::from_millis(if cfg!(all(windows, not(test))) { 90 } else { 0 });

/// Where the rows were when a filter was pressed, so that they can travel from there.
pub struct Glide {
    since: Instant,
    from: Vec<(Row, f32)>,
}

/// How a row looks right now.
pub struct Pose {
    pub rect: Rect,
    pub seen: f32,
    pub selected: bool,
    pub pointed: bool,
}

/// What's in a row, besides its name.
pub struct Inside<'a> {
    pub picture: Option<egui::TextureHandle>,
    pub below: &'a str,
    pub face: Option<Face>,
    /// Also while its code is only fading out.
    pub account: Option<&'a Account>,
    pub covered: bool,
}

#[derive(Clone, Copy, PartialEq)]
pub enum Face {
    Copied,
    Code,
    Hidden,
}

impl App {
    pub fn cog(&mut self, ui: &mut egui::Ui) {
        let (rect, answer) = ui.allocate_exact_size(vec2(30.0, 30.0), Sense::click());
        answer.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, "Settings"));
        let lit = motion::turn(ui.ctx(), answer.id, answer.hovered() || answer.has_focus(), motion::QUICK);
        ui.painter().rect_filled(rect.shrink(1.0), CornerRadius::same(8), Color32::from_white_alpha((lit * 20.0) as u8));
        // It has six teeth, so a sixth of a turn brings it back to where it was.
        let turn = motion::turn(ui.ctx(), answer.id.with("turn"), answer.hovered(), 0.4) / 6.0;
        settings::cog(ui.painter(), Rect::from_center_size(rect.center(), Vec2::splat(18.0)), look().quiet.lerp_to_gamma(look().text, lit), turn);
        if answer.on_hover_text("Settings").clicked() {
            self.open_settings(Section::General);
        }
    }

    pub fn filters(&mut self, ui: &mut egui::Ui) {
        const BETWEEN: f32 = 6.0;
        let (whole, _) = ui.allocate_exact_size(vec2(ui.available_width(), 31.0), Sense::hover());
        let any = motion::turn(ui.ctx(), egui::Id::unique("any filter"), self.tab() != Tab::All, motion::SMOOTH);
        let on = FILTERS.map(|(tab, name, ..)| motion::turn(ui.ctx(), egui::Id::unique(("filter", name)), self.tab() == tab, motion::SMOOTH));
        // The lit one is wider, for its cross.
        let first = (whole.width() - BETWEEN) * (0.5 + 0.09 * (on[0] - on[1]));
        let split = whole.min.x + first;
        let spots = [Rect::from_min_max(whole.min, pos2(split, whole.max.y)), Rect::from_min_max(pos2(split + BETWEEN, whole.min.y), whole.max)];
        let mut pressed = None;
        for (i, (tab, name, picture, colour)) in FILTERS.into_iter().enumerate() {
            let on = on[i];
            let answer = ui.interact(spots[i], egui::Id::unique(("press", name)), Sense::click());
            answer.widget_info(|| egui::WidgetInfo::selected(egui::Role::CheckBox, true, self.tab() == tab, format!("Only {}", name.to_lowercase())));
            let down = motion::turn(ui.ctx(), answer.id.with("down"), answer.is_pointer_button_down_on(), 0.08);
            let over = motion::turn(ui.ctx(), answer.id.with("over"), answer.hovered() || answer.has_focus(), motion::QUICK);
            let spot = spots[i].shrink(down * 1.2);
            let painter = ui.painter();
            let plain = look().panel.lerp_to_gamma(Color32::WHITE, 0.06 + 0.05 * over);
            painter.rect_filled(spot, CornerRadius::same(9), plain.lerp_to_gamma(look().panel.lerp_to_gamma(colour, 0.30 + 0.06 * over), on));
            if on > 0.0 {
                painter.rect_stroke(spot, CornerRadius::same(9), Stroke::new(1.0, colour.gamma_multiply(0.60 * on)), egui::StrokeKind::Inside);
            }
            settings::ring(ui, spot, 9, &answer, look().text);
            // The other one steps back while this one is lit.
            let faded = 1.0 - 0.45 * (any - on).max(0.0) * (1.0 - over);
            let ink = look().quiet.lerp_to_gamma(look().text, on.max(0.35 + 0.65 * over)).gamma_multiply(faded);
            let text = painter.layout_no_wrap(name.to_owned(), bold(13.0), ink);
            let room = 22.0 + text.size().x + 18.0 * on;
            let x = spot.center().x - room / 2.0;
            glyph(painter, picture, Rect::from_center_size(pos2(x + 7.5, spot.center().y), Vec2::splat(15.0)), colour.gamma_multiply(faded));
            let end = x + 22.0 + text.size().x;
            painter.galley(pos2(x + 22.0, spot.center().y - text.size().y / 2.0), text, ink);
            if on > 0.0 {
                glyph(painter, Glyph::Cross, Rect::from_center_size(pos2(end + 12.0, spot.center().y), Vec2::splat(12.0 * on)), look().text.gamma_multiply(0.75 * on));
            }
            if answer.clicked() {
                pressed = Some(if self.tab() == tab { Tab::All } else { tab });
            }
        }
        if let Some(tab) = pressed {
            self.turn_to(tab);
            self.moved = true;
        }
    }

    /// The next filter, for the Tab key.
    pub fn next_filter(&mut self) {
        self.turn_to(match self.tab() {
            Tab::All => Tab::Codes,
            Tab::Codes => Tab::Passwords,
            Tab::Passwords => Tab::All,
        });
    }

    pub(super) fn turn_to(&mut self, tab: Tab) {
        let from = std::mem::take(&mut self.places);
        self.glide = (!motion::calm()).then(|| Glide { since: Instant::now(), from });
        self.tab = tab;
        (self.selected, self.scrolled, self.code_next) = (0, 0, None);
        self.problem.clear();
        self.forget_typed();
        self.fresh = true;
    }

    /// The rows in view, each on its way to where it belongs. What's pressed is always where they're going.
    pub fn rows(&mut self, ui: &mut egui::Ui, shown: &[Row], room: usize) {
        let list: Vec<(usize, &Row)> = shown.iter().enumerate().skip(self.scrolled).take(room).collect();
        let glide = self.glide.take_if(|g| g.since.elapsed().as_secs_f32() >= motion::SMOOTH);
        drop(glide);
        let gone = self.glide.as_ref().map(|g| motion::ease(g.since.elapsed().as_secs_f32() / motion::SMOOTH));
        ui.spacing_mut().item_spacing.y = 0.0;
        let top = ui.cursor().min.y;
        let wide = ui.available_width();
        let left = ui.cursor().min.x;
        // The highlight goes from row to row, under whatever's on them.
        if !list.is_empty() {
            let id = egui::Id::unique("lit row");
            let to = (self.selected - self.scrolled) as f32 * ROW;
            if self.arriving(0) < 1.0 {
                motion::put(ui.ctx(), id, to);
            }
            let y = top + motion::follow(ui.ctx(), id, to, 0.10);
            let ink = look().raised.gamma_multiply(self.arriving(0));
            ui.painter().rect_filled(Rect::from_min_size(pos2(left, y), vec2(wide, ROW)), CornerRadius::same(10), ink);
        }
        let mut places = Vec::new();
        if let (Some(gone), Some(glide)) = (gone, self.glide.take()) {
            for (row, y) in &glide.from {
                if !list.iter().any(|(_, r)| r.key() == row.key()) {
                    let rect = Rect::from_min_size(pos2(left, top + y), vec2(wide, ROW));
                    self.paint_row(ui, row, Pose { rect, seen: 1.0 - (gone * 2.2).min(1.0), selected: false, pointed: false });
                }
            }
            self.glide = Some(glide);
            ui.ctx().request_repaint();
        }
        for (at, (place, row)) in list.into_iter().enumerate() {
            let home = at as f32 * ROW;
            let (mut shift, mut seen) = (0.0, 1.0);
            if let (Some(gone), Some(glide)) = (gone, &self.glide) {
                match glide.from.iter().find(|(r, _)| r.key() == row.key()) {
                    Some((_, y)) => shift = (y - home) * (1.0 - gone),
                    // Not before what was in its place can hardly be read, or there'd be two names on top of each other.
                    None => (shift, seen) = (10.0 * (1.0 - gone), ((gone - 0.35) / 0.65).max(0.0)),
                }
            }
            let here = self.arriving(at);
            if here < 1.0 {
                (shift, seen) = (shift + 7.0 * (1.0 - here), seen * here);
                ui.ctx().request_repaint();
            }
            self.row(ui, place, row, shift, seen);
            places.push((row.clone(), home));
        }
        // Nothing needs drawing while it's out of sight.
        let due = places.iter().filter_map(|(row, _)| self.account(row.code?)).map(due).min();
        if self.window.visible() && let Some(due) = due.filter(|due| *due < Duration::MAX) {
            ui.ctx().request_repaint_after(due);
        }
        self.places = places;
    }

    /// How far a row has come in since the popup opened. Each starts a moment after the one above it.
    fn arriving(&self, at: usize) -> f32 {
        if motion::calm() {
            return 1.0;
        }
        let since = self.opened.elapsed().saturating_sub(UNSEEN).as_secs_f32() - at as f32 * 0.022;
        motion::ease(since / ARRIVE)
    }

    fn row(&mut self, ui: &mut egui::Ui, place: usize, row: &Row, shift: f32, seen: f32) {
        let (rect, _) = ui.allocate_exact_size(vec2(ui.available_width(), ROW), Sense::hover());
        let key = row.key();
        let id = egui::Id::unique(("row", &key, place));
        let code_width = match row.code.and_then(|code| self.account(code)) {
            Some(account) if !matches!(account.kind, Kind::Counter { .. }) => WIDE + 9.0,
            Some(_) => 80.0,
            None if row.login.is_some() => WIDE + 9.0,
            None => 0.0,
        };
        let (left, right) = rect.split_left_right_at_x(rect.max.x - code_width);
        let name = ui.interact(left, id.with("name"), Sense::click());
        name.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, format!("{} {}", row.name, row.user)));
        let code = ui.interact(right, id.with("code"), Sense::click());
        if row.code.is_some() {
            code.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, format!("Copy the {} code", row.name)));
        }
        let pointed = name.hovered() || code.hovered();
        if pointed && ui.input(|i| i.pointer.delta() != Vec2::ZERO) {
            self.selected = place;
        }
        self.paint_row(ui, row, Pose { rect: rect.translate(vec2(0.0, shift)), seen, selected: self.selected == place, pointed });

        if name.secondary_clicked() || code.secondary_clicked() {
            let whole = self.rows.iter().find(|r| r.key() == key).unwrap_or(row).clone();
            self.go(Page::Login(Box::new(whole)));
        } else if self.copied.is_none() && shift.abs() < ROW / 2.0 {
            // While it's still far from where it belongs, another one is under the mouse.
            if row.code.is_some() && (code.clicked() || (name.clicked() && row.login.is_none())) {
                self.copy_code(row);
            } else if name.clicked() || code.clicked() {
                self.copy_password(row);
            }
        }
    }

    fn paint_row(&mut self, ui: &egui::Ui, row: &Row, pose: Pose) {
        let key = row.key();
        let next = self.copied.is_none() && self.wants_code() == Some(&key);
        let below = self.under_popup(row);
        let picture = row.icon.and_then(|icon| self.picture(ui.ctx(), icon));
        // In the passwords a login has no code of its own, but it may still be fading out.
        let account = row.code.or_else(|| self.rows.iter().find(|r| r.key() == key)?.code).and_then(|code| self.account(code));
        let face = if self.copied.as_ref().is_some_and(|(what, _)| *what == key) {
            Some(Face::Copied)
        } else if row.code.is_some() {
            Some(Face::Code)
        } else {
            self.password(row).map(|_| Face::Hidden)
        };
        let covered = self.settings.hide_codes && !next && !pose.pointed;
        draw_row(ui, row, pose, Inside { picture, below, face, account, covered });
    }
}

/// One row of the popup. The settings show what it looks like with it.
pub fn draw_row(ui: &egui::Ui, row: &Row, pose: Pose, inside: Inside<'_>) {
    let look = look();
    let Pose { rect, seen, selected, .. } = pose;
    let Inside { picture, below, face, account, covered } = inside;
    let key = row.key();
    let mut painter = ui.painter().clone();
    painter.multiply_opacity(seen);
    let icon = Rect::from_min_size(pos2(rect.min.x + 10.0, rect.center().y - ICON / 2.0), Vec2::splat(ICON));
    settings::logo(&painter, icon, picture.as_ref(), &row.name);
    let end = pos2(rect.max.x - 9.0, rect.center().y);
    let mut edge = end.x;
    for one in [Face::Copied, Face::Code, Face::Hidden] {
        let on = motion::turn(ui.ctx(), egui::Id::unique(("face", &key, one as u8)), face == Some(one), motion::SMOOTH);
        if on == 0.0 {
            continue;
        }
        let mut painter = painter.clone();
        // What leaves is out of the way before what comes is there.
        painter.multiply_opacity(if face == Some(one) { on } else { (on * 2.0 - 1.0).max(0.0) });
        let end = end + vec2(8.0 * (1.0 - on), 0.0);
        let start = match one {
            Face::Copied => {
                let start = painter.text(end, Align2::RIGHT_CENTER, "Copied", bold(13.5), COPIED).min.x - 20.0;
                tick(&painter, Rect::from_center_size(pos2(start + 7.0, end.y), Vec2::splat(15.0)), on);
                start
            }
            Face::Code => {
                let Some(account) = account else { continue };
                code_boxes(&painter, end, account, covered)
            }
            Face::Hidden => {
                let lit = motion::turn(ui.ctx(), egui::Id::unique(("lit", &key)), selected, motion::QUICK);
                hidden(&painter, end, lit)
            }
        };
        if face == Some(one) {
            edge = start;
        }
    }
    let start = icon.max.x + 12.0;
    let room = edge - start - 10.0;
    // "Epic Games (main)": what's in the brackets tells it from the others, so if there's no room it goes below.
    let (mut name, mut below) = (row.name.as_str(), std::borrow::Cow::from(below));
    if let Some((first, inside)) = name.strip_suffix(')').and_then(|rest| rest.rsplit_once(" ("))
        && painter.layout_no_wrap(name.to_owned(), bold(14.5), look.text).size().x > room
    {
        name = first;
        below = if below.is_empty() { inside.to_owned().into() } else { format!("{inside} · {below}").into() };
    }
    let top = if below.is_empty() { rect.center().y - 9.0 } else { rect.min.y + 8.0 };
    line(&painter, pos2(start, top), room, name, bold(14.5), look.text);
    let below = cut_middle(&painter, room, &below, medium(12.0));
    line(&painter, pos2(start, rect.min.y + 28.0), room, &below, medium(12.0), look.quiet);
}

/// A password that isn't shown: always the same stars, so not even its length is given away. As wide as a code, so they
/// line up. Gives where it starts.
pub fn hidden(painter: &egui::Painter, end: egui::Pos2, lit: f32) -> f32 {
    const STARS: usize = 6;
    let near = |v: f32| (v * painter.ctx().pixels_per_point()).round() / painter.ctx().pixels_per_point();
    let spot = Rect::from_min_max(pos2(near(end.x - WIDE), near(end.y - 12.5)), pos2(near(end.x), near(end.y + 12.5)));
    painter.rect_filled(spot, CornerRadius::same(5), Color32::from_white_alpha((26.0 + 26.0 * lit) as u8));
    let pen = Stroke::new(1.5, look().quiet.lerp_to_gamma(look().text, 0.35 + 0.65 * lit));
    for i in 0..STARS {
        let middle = spot.center() + vec2((i as f32 - (STARS - 1) as f32 / 2.0) * 14.0, 0.0);
        for arm in 0..3 {
            let to = egui::Vec2::angled(std::f32::consts::FRAC_PI_2 + arm as f32 * std::f32::consts::PI / 3.0) * 3.3;
            painter.line_segment([middle - to, middle + to], pen);
        }
    }
    spot.min.x
}

/// A tick that's drawn as if by hand, `on` being how much of it is there.
pub fn tick(painter: &egui::Painter, spot: Rect, on: f32) {
    let at = |x: f32, y: f32| spot.min + vec2(x, y) * (spot.width() / 24.0);
    let (a, b, c) = (at(5.0, 12.8), at(10.0, 17.6), at(19.4, 7.2));
    let (down, up) = ((on / 0.35).min(1.0), ((on - 0.35) / 0.65).clamp(0.0, 1.0));
    let mut points = vec![a, a + (b - a) * down];
    if up > 0.0 {
        points.push(b + (c - b) * up);
    }
    painter.add(egui::Shape::line(points, Stroke::new(1.8, COPIED)));
}

thread_local! {
    /// Whether the boxes empty as the time runs out: a setting, kept here for everything that draws a code.
    static COUNTS_DOWN: Cell<bool> = const { Cell::new(true) };
}

pub fn count_down(on: bool) {
    COUNTS_DOWN.set(on);
}

/// The last seconds of a code, when it had better be left alone.
const HURRY: f32 = 5.0;
/// How long the numbers take to roll over to the next code.
const ROLL: f32 = 0.30;

/// When an account's code should be drawn again.
pub fn due(account: &Account) -> Duration {
    let period = match account.kind {
        Kind::Counter { .. } => return Duration::MAX,
        Kind::Steam => 30,
        Kind::Time { period } => period,
    };
    let time = now();
    let into = Duration::new(time.as_secs() % period, time.subsec_nanos());
    let left = Duration::from_secs(period) - into;
    if into.as_secs_f32() < ROLL && !motion::calm() {
        Duration::ZERO
    } else if COUNTS_DOWN.get() {
        left.min(Duration::from_millis(250))
    } else {
        // Only when it changes colour, and then when it changes.
        left.checked_sub(Duration::from_secs_f32(HURRY)).filter(|d| !d.is_zero()).unwrap_or(left)
    }
}

/// An account's code as it is now, ending at `end`, counting down and rolling over by itself. Gives where it starts.
/// Whoever draws it asks for the next frame, going by `due`.
pub fn code_boxes(painter: &egui::Painter, end: egui::Pos2, account: &Account, covered: bool) -> f32 {
    code_boxes_at(painter, end, account, covered, 1.0)
}

/// `grown` is how many times as large as in the list.
fn code_boxes_at(painter: &egui::Painter, end: egui::Pos2, account: &Account, covered: bool, grown: f32) -> f32 {
    let period = match account.kind {
        Kind::Counter { .. } => return painter.text(end, Align2::RIGHT_CENTER, "Get code", bold(13.5), look().accent).min.x,
        Kind::Steam => 30,
        Kind::Time { period } => period,
    };
    let time = now();
    let into = (time.as_secs() % period) as f32 + time.subsec_millis() as f32 / 1000.0;
    let left = period as f32 - into;
    let hurry = left <= HURRY;
    let full = if COUNTS_DOWN.get() { left / period as f32 } else { 1.0 };
    let code = account.code_at(time.as_secs());
    if covered {
        boxes(painter, end, &"•".repeat(code.len()), full, hurry, grown);
    } else if into < ROLL && !motion::calm() {
        let before = account.code_at(time.as_secs() - period);
        roll(painter, end, &code, &before, motion::ease(into / ROLL), full, false, grown);
    } else {
        boxes(painter, end, &code, full, hurry, grown);
    }
    end.x - WIDE * grown
}

/// The same as `code_boxes`, `grown` times as large.
pub fn sized_boxes(painter: &egui::Painter, end: egui::Pos2, account: &Account, covered: bool, grown: f32) {
    code_boxes_at(painter, end, account, covered, grown);
}

/// How many seconds a code still has, if it runs out at all.
pub fn left(account: &Account) -> Option<u64> {
    let period = match account.kind {
        Kind::Counter { .. } => return None,
        Kind::Steam => 30,
        Kind::Time { period } => period,
    };
    Some(period - now().as_secs() % period)
}

/// The same as `code_boxes`, large and around `middle`.
pub fn large_boxes(painter: &egui::Painter, middle: egui::Pos2, account: &Account, covered: bool) {
    code_boxes_at(painter, middle + vec2(WIDE * LARGE / 2.0, 0.0), account, covered, LARGE);
}

const LARGE: f32 = 1.75;

/// Every code is as wide as one of six numbers, so that they line up.
pub const WIDE: f32 = 116.0;

/// How wide one number's box is, and the gap that splits a code into halves. Steam has five letters, others up to eight numbers.
fn box_size(count: usize) -> (f32, f32) {
    let gap = if count.is_multiple_of(2) { 7.0 } else { 0.0 };
    let between = count.saturating_sub(1) as f32 * BETWEEN + if gap > 0.0 { gap - BETWEEN } else { 0.0 };
    ((WIDE - between) / count.max(1) as f32, gap)
}

const BETWEEN: f32 = 2.5;

/// A code ending at `end` with every number in a box of its own. The boxes empty from the right as time runs out.
fn boxes(painter: &egui::Painter, end: egui::Pos2, code: &str, left: f32, hurry: bool, grown: f32) {
    roll(painter, end, code, code, 1.0, left, hurry, grown);
}

/// The same, with the numbers that changed on their way in from below.
#[allow(clippy::too_many_arguments)]
fn roll(painter: &egui::Painter, end: egui::Pos2, code: &str, before: &str, come: f32, left: f32, hurry: bool, grown: f32) {
    let count = code.chars().count();
    let (width, gap) = box_size(count);
    let (width, gap, between) = (width * grown, gap * grown, BETWEEN * grown);
    let round = CornerRadius::same((5.0 * grown) as u8);
    let (full, empty) = if hurry { (AMBER.gamma_multiply(0.42), AMBER.gamma_multiply(0.10)) } else { (Color32::from_white_alpha(52), Color32::from_white_alpha(14)) };
    let font = bold(grown * if count > 6 { 13.0 } else { 15.0 });
    let scale = painter.ctx().pixels_per_point();
    let mut x = end.x - WIDE * grown;
    for (i, (letter, old)) in code.chars().zip(before.chars()).enumerate() {
        // On whole pixels, so every box has equally crisp edges.
        let near = |v: f32| (v * scale).round() / scale;
        let spot = Rect::from_min_max(pos2(near(x), near(end.y - 12.5 * grown)), pos2(near(x + width), near(end.y + 12.5 * grown)));
        let filled = (left * count as f32 - i as f32).clamp(0.0, 1.0);
        painter.rect_filled(spot, round, empty);
        if filled > 0.0 {
            let part = Rect::from_min_max(spot.min, pos2(spot.min.x + spot.width() * filled, spot.max.y));
            painter.with_clip_rect(part.intersect(painter.clip_rect())).rect_filled(spot, round, full);
        }
        let ink = if letter == '•' { look().quiet } else { look().text };
        if come < 1.0 && letter != old {
            let inside = painter.with_clip_rect(spot.intersect(painter.clip_rect()));
            inside.text(spot.center() - vec2(0.0, 22.0 * grown * come), Align2::CENTER_CENTER, old, font.clone(), ink.gamma_multiply(1.0 - come));
            inside.text(spot.center() + vec2(0.0, 22.0 * grown * (1.0 - come)), Align2::CENTER_CENTER, letter, font.clone(), ink);
        } else {
            painter.text(spot.center(), Align2::CENTER_CENTER, letter, font.clone(), ink);
        }
        x += width + if gap > 0.0 && i + 1 == count / 2 { gap } else { between };
    }
}
