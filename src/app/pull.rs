//! The popup can be pulled to another size by its edges, without anything there that says so: only the pointer changes. It stays where it
//! is, right over its icon, so a side that's pulled takes the other one along. Two clicks on an edge bring back the size it came with.
//!
//! The window is no bigger than what's seen of it, and Windows draws its shadow. So it gets each new size together with the picture
//! that goes with it, right after the screen has shown the one before.

use super::{WIDTH, motion};
use crate::platform::{self, Window};
#[cfg(windows)]
pub use crate::taskbar::{Aim, Screen};
use eframe::egui::{Context, CursorIcon, Id, PointerButton, Pos2, Rect, Sense, Ui, Vec2};
use std::{
    cell::{Cell, RefCell},
    path::{Path, PathBuf},
};

/// How far the edge reaches into it. Beyond it is another window.
const IN: f32 = 6.0;
/// From a corner it goes both ways.
const CORNER: f32 = 16.0;
/// The pointer may move this far before it counts, in the screen's own dots.
const SHAKE: i32 = 3;
const FILE: &str = "popup-size.json";

/// How small and how big what's shown can be, without its shadow. The smallest is the size it has by itself.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Limits {
    pub least: Vec2,
    pub most: Vec2,
}

/// What someone pulled it to. What nobody pulled follows what's in it, as ever.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
struct Pulled {
    wide: Option<f32>,
    high: Option<f32>,
}

/// Which way an edge goes: -1 for the left side or the top, 1 for the right side or the bottom.
#[derive(Clone, Copy, Debug, PartialEq)]
struct Way {
    x: i32,
    y: i32,
}

#[derive(Clone, Copy, Debug)]
enum Doing {
    /// Held by the mouse: where that was, which edge, and how big everything was. Only once it has moved does the window grow.
    Held { way: Way, at: (i32, i32), size: Vec2, moves: bool },
    /// On its way back to the size it came with.
    Back { from: Vec2, to: Vec2 },
}

#[derive(Default)]
struct State {
    file: Option<PathBuf>,
    pulled: Pulled,
    doing: Option<Doing>,
    /// How wide it can get.
    most: f32,
    /// The screen's.
    scale: f32,
}

thread_local! {
    /// The app and its window live on one thread.
    static STATE: RefCell<State> = RefCell::new(State { scale: 1.0, most: WIDTH, ..State::default() });
    static WIDE: Cell<f32> = const { Cell::new(WIDTH) };
}

/// Once, at the start: what it was pulled to the last time.
pub fn remember(folder: &Path) {
    let file = folder.join(FILE);
    let pulled = std::fs::read_to_string(&file).map_or(Pulled::default(), |text| read(&text));
    STATE.with_borrow_mut(|state| (state.file, state.pulled) = (Some(file), pulled));
}

fn read(text: &str) -> Pulled {
    let number = |name: &str| {
        let rest = text.split_once(&format!("\"{name}\""))?.1.trim_start().strip_prefix(':')?.trim_start();
        let end = rest.find(|letter: char| !letter.is_ascii_digit()).unwrap_or(rest.len());
        rest[..end].parse::<u16>().ok().map(f32::from)
    };
    Pulled { wide: number("wide"), high: number("high") }
}

fn written(pulled: Pulled) -> String {
    let part = |name: &str, size: Option<f32>| size.map_or(format!("\"{name}\": null"), |size| format!("\"{name}\": {}", size.round() as u16));
    format!("{{ {}, {} }}\n", part("wide", pulled.wide), part("high", pulled.high))
}

fn keep(state: &State) {
    let Some(file) = state.file.as_ref().filter(|_| !platform::is_aside()) else { return };
    if state.pulled == Pulled::default() {
        let _ = std::fs::remove_file(file);
    } else if let Some(folder) = file.parent() {
        // Only a size: if it can't be written, the popup is as it always was the next time.
        let _ = std::fs::create_dir_all(folder).and_then(|()| std::fs::write(file, written(state.pulled)));
    }
}

/// For tests and pictures: as if someone had pulled it to that.
pub fn pull_to(wide: Option<f32>, high: Option<f32>) {
    STATE.with_borrow_mut(|state| state.pulled = Pulled { wide, high });
}

/// Back to the size it came with, as when a setting says how big it should be.
pub fn forget() {
    STATE.with_borrow_mut(|state| {
        if state.pulled != Pulled::default() {
            state.pulled = Pulled::default();
            keep(state);
        }
    });
}

/// Whether someone pulled it higher than it is by itself. What's in it may spread out then.
pub fn is_high() -> bool {
    STATE.with_borrow(|state| state.pulled.high.is_some())
}

/// How wide the sheet is that's drawn just now. Everything in it goes by that.
pub fn wide() -> f32 {
    WIDE.get()
}

/// At the start of each picture. `most` is how wide the popup's main page can get.
pub fn begin(ctx: &Context, most: f32) {
    STATE.with_borrow_mut(|state| {
        (state.scale, state.most) = (ctx.pixels_per_point(), most);
        if let Some(Doing::Back { from, to }) = state.doing {
            state.pulled = match motion::run(ctx, going(), motion::SMOOTH) {
                Some(gone) => {
                    let now = from + (to - from) * motion::ease(gone / motion::SMOOTH);
                    Pulled { wide: Some(now.x), high: Some(now.y) }
                }
                None => {
                    state.doing = None;
                    Pulled::default()
                }
            };
        }
    });
    WIDE.set(across());
}

/// How wide the popup is pulled, as far as there's room for that.
pub fn across() -> f32 {
    let (wide, most, scale) = STATE.with_borrow(|state| (state.pulled.wide, state.most, state.scale));
    wide.map_or(WIDTH, |wide| wide.min(most).min(free().0 / scale).max(WIDTH))
}

/// For a page that's always as wide as it came.
pub fn plain() {
    WIDE.set(WIDTH);
}

/// How high the sheet is: what it was pulled to, between these two and as far as there's room for it. By itself it's `least`.
pub fn high(least: f32, most: f32) -> f32 {
    let (high, scale) = STATE.with_borrow(|state| (state.pulled.high, state.scale));
    high.map_or(least, |high| high.min(most).min(free().1 / scale).max(least))
}

/// How wide and high it can get where it is, in the screen's own dots.
fn free() -> (f32, f32) {
    platform::stand().map_or((f32::INFINITY, f32::INFINITY), |(screen, aim)| {
        ((screen.work.right - screen.work.left - 2 * screen.gap) as f32, screen.free(&aim) as f32)
    })
}

/// Whether it's being pulled, or on its way back.
pub fn busy() -> bool {
    STATE.with_borrow(|state| state.doing.is_some_and(|doing| !matches!(doing, Doing::Held { moves: false, .. })))
}

/// It's closing, so whoever held it holds nothing any more.
pub fn let_go() {
    STATE.with_borrow_mut(|state| {
        if state.doing.take().is_some() {
            keep(state);
        }
    });
}

fn dots(size: Vec2, scale: f32) -> (i32, i32) {
    let size = (size * scale).round();
    (size.x as i32, size.y as i32)
}

/// The edge that's there, if the pointer is on one.
fn way_at(sheet: Rect, at: Pos2) -> Option<Way> {
    if !sheet.expand(1.0).contains(at) || sheet.shrink(IN).contains(at) {
        return None;
    }
    let corner = CORNER;
    let side = |at: f32, low: f32, high: f32, far: f32| if at < low + far { -1 } else if at > high - far { 1 } else { 0 };
    let near = (side(at.x, sheet.left(), sheet.right(), IN), side(at.y, sheet.top(), sheet.bottom(), IN));
    // Close to the end of an edge it's the corner.
    let x = if near.1 != 0 { side(at.x, sheet.left(), sheet.right(), corner) } else { near.0 };
    let y = if near.0 != 0 { side(at.y, sheet.top(), sheet.bottom(), corner) } else { near.1 };
    Some(Way { x, y })
}

/// Only the ways it can go: not down through the bar, and not where the screen ends.
fn can(way: Way, screen: &Screen, aim: &Aim, size: (i32, i32)) -> Option<Way> {
    let edge = |w: i32| {
        let x = screen.put(aim, (w, size.1)).0;
        if way.x < 0 { x } else { x + w }
    };
    let x = if way.x != 0 && edge(size.0 + 40) != edge(size.0) { way.x } else { 0 };
    let y = if way.y == if aim.hangs { 1 } else { -1 } { way.y } else { 0 };
    (x != 0 || y != 0).then_some(Way { x, y })
}

/// How wide the window is once that side is as far along as the mouse took it. Over the middle of the icon the other side goes along,
/// until that's at the end of the screen.
fn wide_for(way: i32, screen: &Screen, aim: &Aim, from: i32, by: i32) -> i32 {
    let edge = |w: i32| {
        let x = screen.put(aim, (w, 0)).0;
        if way < 0 { -x } else { x + w }
    };
    let want = edge(from) + by * way;
    // Further out with every dot it gets wider, or not at all.
    let (mut low, mut high) = (0, from + 2 * by.abs() + 2);
    while low < high {
        let mid = (low + high) / 2;
        if edge(mid) < want { low = mid + 1 } else { high = mid }
    }
    low
}

/// The edge that's there and can be pulled.
fn edge(sheet: Rect, at: Pos2, scale: f32) -> Option<Way> {
    let way = way_at(sheet, at)?;
    let (screen, aim) = platform::stand()?;
    can(way, &screen, &aim, dots(sheet.size(), scale))
}

/// The edges, after everything else on the sheet, as they're over all of it. `limits` are those of the page that's shown, and `taken`
/// says whether something else is there.
pub fn edges(ui: &Ui, sheet: Rect, limits: Limits, taken: impl Fn(Pos2) -> bool) {
    let (ctx, scale) = (ui.ctx(), ui.ctx().pixels_per_point());
    let Some(pointer) = ctx.input(|i| i.pointer.latest_pos()) else { return };
    // On a busy PC it has gone on by the time anyone looks where it was pressed.
    let origin = ctx.input(|i| i.pointer.press_origin().filter(|_| i.pointer.primary_pressed())).unwrap_or(pointer);
    let doing = STATE.with_borrow(|state| state.doing);
    let (pressed, down, twice) = ctx.input(|i| (i.pointer.primary_pressed(), i.pointer.any_down(), i.pointer.button_double_clicked(PointerButton::Primary)));
    let way = match doing {
        Some(Doing::Held { way, .. }) => way,
        Some(Doing::Back { .. }) => return,
        // What's held elsewhere goes on past it.
        None if down && !pressed || taken(origin) => return,
        None => match edge(sheet, origin, scale) {
            Some(way) => way,
            None => return,
        },
    };
    // So that nothing under it is pointed at or pressed.
    ui.interact(Rect::from_center_size(pointer, Vec2::splat(2.0)), Id::unique("the popup's edge"), Sense::click_and_drag());
    ctx.set_cursor_icon(match (way.x, way.y) {
        (0, _) => CursorIcon::ResizeVertical,
        (_, 0) => CursorIcon::ResizeHorizontal,
        (x, y) if x == y => CursorIcon::ResizeNwSe,
        _ => CursorIcon::ResizeNeSw,
    });
    let (Some(mouse), Some((screen, aim))) = (platform::pointer_at(), platform::stand()) else { return };
    STATE.with_borrow_mut(|state| {
        match &mut state.doing {
            _ if twice => {
                state.pulled = Pulled::default();
                keep(state);
                if sheet.size() != limits.least {
                    state.doing = Some(Doing::Back { from: sheet.size(), to: limits.least });
                    motion::begin(ctx, going());
                } else {
                    state.doing = None;
                }
            }
            None if pressed => {
                let gone = (pointer - origin) * scale;
                let at = (mouse.0 - gone.x.round() as i32, mouse.1 - gone.y.round() as i32);
                state.doing = Some(Doing::Held { way, at, size: sheet.size(), moves: false });
                ctx.request_repaint();
            }
            Some(Doing::Held { at, size, moves, .. }) if down => {
                let by = (mouse.0 - at.0, mouse.1 - at.1);
                if !*moves && by.0.abs().max(by.1.abs()) < SHAKE {
                    return;
                }
                *moves = true;
                if way.x != 0 {
                    let wide = wide_for(way.x, &screen, &aim, dots(*size, scale).0, by.0);
                    state.pulled.wide = Some((wide as f32 / scale).clamp(limits.least.x, limits.most.x));
                }
                if way.y != 0 {
                    state.pulled.high = Some((size.y + (by.1 * way.y) as f32 / scale).clamp(limits.least.y, limits.most.y));
                }
                ctx.request_repaint();
            }
            Some(Doing::Held { moves, .. }) => {
                let moved = *moves;
                state.doing = None;
                if moved {
                    // Pulled all the way back it's as it came, and follows what's in it again.
                    if way.x != 0 && state.pulled.wide.is_some_and(|wide| wide <= limits.least.x + 1.0) {
                        state.pulled.wide = None;
                    }
                    if way.y != 0 && state.pulled.high.is_some_and(|high| high <= limits.least.y + 1.0) {
                        state.pulled.high = None;
                    }
                    keep(state);
                    ctx.request_repaint();
                }
            }
            _ => {}
        }
    });
}

fn going() -> Id {
    Id::unique("the popup's size")
}

/// Gives the window its size, in the screen's own dots. It's drawn right after this.
pub fn place(window: Window, size: (i32, i32)) {
    if busy() {
        platform::between_pictures();
    }
    window.place(Some(size));
}

/// Nobody pulls anything there, so only as much as it takes to build it.
#[cfg(not(any(windows, all(target_os = "linux", not(test)))))]
mod nowhere {
    pub struct Edges {
        pub left: i32,
        pub right: i32,
    }
    pub struct Screen {
        pub work: Edges,
        pub gap: i32,
    }
    pub struct Aim {
        pub hangs: bool,
    }
    impl Screen {
        pub fn put(&self, _: &Aim, _: (i32, i32)) -> (i32, i32) {
            (0, 0)
        }
        pub fn free(&self, _: &Aim) -> i32 {
            0
        }
    }
}
#[cfg(all(target_os = "linux", not(test)))]
pub use crate::platform::{Aim, Screen};
#[cfg(not(any(windows, all(target_os = "linux", not(test)))))]
pub use nowhere::{Aim, Screen};
