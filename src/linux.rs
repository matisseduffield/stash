//! The few things only the operating system can do, on Linux. The window runs through X11, also on Wayland: there no program may say where
//! its window goes, and this one belongs beside its icon.

#[path = "linux/guard.rs"]
mod guard;
#[path = "linux/screen.rs"]
mod screen;

pub use screen::{Aim, Screen};

use super::Shortcut;
use crate::fill::{Edges, Order, Seen, Why};
use arboard::{Clipboard, SetExtLinux};
use eframe::egui::{self, ViewportCommand, ViewportId};
use ksni::blocking::{Handle, TrayMethods};
use std::{
    collections::HashMap,
    io::{Read, Write},
    os::unix::{fs::PermissionsExt, net::{UnixListener, UnixStream}},
    path::{Path, PathBuf},
    process::{Command, Stdio},
    sync::{
        Mutex, OnceLock,
        atomic::{AtomicBool, AtomicU32, Ordering::Relaxed},
        mpsc,
    },
    time::{Duration, Instant},
};
use stash::NAME;
use x11rb::{
    connection::Connection,
    protocol::{
        Event as XEvent,
        randr::ConnectionExt as _,
        xproto::{AtomEnum, ClientMessageEvent, ConfigureWindowAux, ConnectionExt as _, EventMask, GrabMode, ImageFormat, MapState, ModMask, PropMode, StackMode},
    },
    rust_connection::RustConnection,
    wrapper::ConnectionExt as _,
};
use zbus::zvariant::{OwnedValue, Value};
use zeroize::{Zeroize, Zeroizing};

pub const CAN_SCAN: bool = true;
pub const CAN_REMEMBER: bool = true;
pub const CAN_START: bool = true;
pub const CAN_FILL: bool = false;
pub const CAN_RENEW: bool = true;
pub const CAN_HIDE: bool = false;
pub const SYSTEM: &str = "the computer";
/// Few desktops round a window without a frame, so it draws its own corners.
pub const ROUND: u8 = 12;
/// The bar shows the menu itself.
pub const HAS_MENU: bool = false;

#[derive(Clone, Copy, PartialEq)]
#[allow(dead_code)]
pub enum Event {
    Opened,
    Menu,
    Settings,
    Closed,
    Beside,
    Quit,
    Locked,
    Tick,
    Seen,
}

/// Between the popup and the edges of the screen.
const GAP: i32 = 8;

static CTX: OnceLock<egui::Context> = OnceLock::new();
static TELL: OnceLock<Box<dyn Fn(Event) + Send + Sync>> = OnceLock::new();
static VISIBLE: AtomicBool = AtomicBool::new(false);
static SPREAD: AtomicBool = AtomicBool::new(false);
static CENTRED: AtomicBool = AtomicBool::new(false);
static HIDDEN_AT: Mutex<Option<Instant>> = Mutex::new(None);
static ANCHOR: Mutex<Option<(i32, i32)>> = Mutex::new(None);
/// Where the window belongs, and since when.
static WANTED: Mutex<Option<((i32, i32), Instant)>> = Mutex::new(None);
static ID: AtomicU32 = AtomicU32::new(0);

fn tell(event: Event) {
    if let Some(tell) = TELL.get() {
        tell(event);
    }
}

fn command(command: ViewportCommand) {
    if let Some(ctx) = CTX.get() {
        ctx.send_viewport_cmd_to(ViewportId::ROOT, command);
        ctx.request_repaint_of(ViewportId::ROOT);
    }
}

// ------------------------------------------------------------ the screen

struct X {
    line: RustConnection,
    root: u32,
}

/// Started together with the desktop, its screen may not answer yet.
fn wait_for_screen() {
    for _ in 0..40 {
        if x().is_some() {
            break;
        }
        std::thread::sleep(Duration::from_millis(250));
    }
    // A desktop says how big things should be. One that doesn't shows all of them as they are, and working it out from how big a screen
    // claims to be would make Stash alone twice as big.
    const SIZED: &str = "WINIT_X11_SCALE_FACTOR";
    if std::env::var_os(SIZED).is_none() && x().is_some_and(|x| !x.says_how_big()) {
        // SAFETY: before the window's there, and nothing else of ours reads or changes these.
        unsafe { std::env::set_var(SIZED, "1") };
    }
}

/// The line to the screen, once there is one. That it couldn't be had yet isn't remembered, and it's never let go of again: without it the
/// popup would be open somewhere nobody can see.
fn x() -> Option<&'static X> {
    static X11: OnceLock<X> = OnceLock::new();
    if let Some(x) = X11.get() {
        return Some(x);
    }
    let (line, screen) = x11rb::connect(None).ok()?;
    let root = line.setup().roots[screen].root;
    Some(X11.get_or_init(|| X { line, root }))
}

impl X {
    fn says_how_big(&self) -> bool {
        let read = |window: u32, name: &str| {
            let found = self.line.get_property(false, window, self.atom(name)?, AtomEnum::ANY, 0, 1 << 16).ok()?.reply().ok()?.value;
            Some(found)
        };
        let has = |text: Option<Vec<u8>>, what: &[u8]| text.is_some_and(|text| text.windows(what.len()).any(|part| part == what));
        let keeper = self.atom("_XSETTINGS_S0").and_then(|name| Some(self.line.get_selection_owner(name).ok()?.reply().ok()?.owner)).filter(|window| *window != 0);
        has(keeper.and_then(|window| read(window, "_XSETTINGS_SETTINGS")), b"Xft/DPI") || has(read(self.root, "RESOURCE_MANAGER"), b"Xft.dpi")
    }

    fn atom(&self, name: &str) -> Option<u32> {
        Some(self.line.intern_atom(false, name.as_bytes()).ok()?.reply().ok()?.atom)
    }

    fn numbers(&self, window: u32, name: &str) -> Option<Vec<u32>> {
        let found = self.line.get_property(false, window, self.atom(name)?, AtomEnum::ANY, 0, 64).ok()?.reply().ok()?;
        Some(found.value32()?.collect())
    }

    /// Asks whoever looks after the windows for something about ours.
    fn ask(&self, name: &str, data: [u32; 5]) {
        let (id, Some(kind)) = (ID.load(Relaxed), self.atom(name)) else { return };
        let _ = self.line.send_event(false, self.root, EventMask::SUBSTRUCTURE_REDIRECT | EventMask::SUBSTRUCTURE_NOTIFY, ClientMessageEvent::new(32, id, kind, data));
        let _ = self.line.flush();
    }

    /// The popup stays out of the taskbar and over everything. The settings are an ordinary window.
    fn ordinary(&self, on: bool) {
        const STATES: [&str; 3] = ["_NET_WM_STATE_SKIP_TASKBAR", "_NET_WM_STATE_SKIP_PAGER", "_NET_WM_STATE_ABOVE"];
        // Asking only counts for a window that's there. One that's still to come says it by itself.
        let id = ID.load(Relaxed);
        let away = self.line.get_window_attributes(id).ok().and_then(|asked| asked.reply().ok()).is_some_and(|now| now.map_state == MapState::UNMAPPED);
        if let (true, Some(all)) = (away, self.atom("_NET_WM_STATE")) {
            let states: Vec<u32> = STATES.iter().filter(|_| !on).filter_map(|name| self.atom(name)).collect();
            let _ = self.line.change_property32(PropMode::REPLACE, id, all, AtomEnum::ATOM, &states);
            let _ = self.line.flush();
            return;
        }
        for name in STATES {
            if let Some(state) = self.atom(name) {
                self.ask("_NET_WM_STATE", [u32::from(!on), state, 0, 1, 0]);
            }
        }
    }

    fn front(&self) {
        self.ask("_NET_ACTIVE_WINDOW", [2, x11rb::CURRENT_TIME, 0, 0, 0]);
    }

    fn pointer(&self) -> Option<(i32, i32)> {
        let at = self.line.query_pointer(self.root).ok()?.reply().ok()?;
        Some((at.root_x.into(), at.root_y.into()))
    }

    /// The screen this is on, and how much of it bars leave free.
    fn room(&self, at: Option<(i32, i32)>) -> Option<(Edges, Edges)> {
        let all = self.line.randr_get_monitors(self.root, true).ok()?.reply().ok()?.monitors;
        let edges = |m: &x11rb::protocol::randr::MonitorInfo| (i32::from(m.x), i32::from(m.y), i32::from(m.x) + i32::from(m.width), i32::from(m.y) + i32::from(m.height));
        let holds = |e: &Edges| at.is_some_and(|(x, y)| (e.0..e.2).contains(&x) && (e.1..e.3).contains(&y));
        let screen = all.iter().map(edges).find(holds).or_else(|| all.iter().find(|m| m.primary).or(all.first()).map(edges))?;
        let free = self.numbers(self.root, "_NET_WORKAREA").filter(|all| all.len() >= 4).map_or(screen, |all| {
            let all = [all[0], all[1], all[2], all[3]].map(|n| n as i32);
            (screen.0.max(all[0]), screen.1.max(all[1]), screen.2.min(all[0] + all[2]), screen.3.min(all[1] + all[3]))
        });
        // Nothing sensible was said.
        Some((screen, if free.2 - free.0 < 200 || free.3 - free.1 < 200 { screen } else { free }))
    }

    fn place_of(&self) -> Option<(i32, i32)> {
        let at = self.line.translate_coordinates(ID.load(Relaxed), self.root, 0, 0).ok()?.reply().ok()?;
        Some((at.dst_x.into(), at.dst_y.into()))
    }

    fn put(&self, (x, y): (i32, i32)) {
        let _ = self.line.configure_window(ID.load(Relaxed), &ConfigureWindowAux::new().x(x).y(y).stack_mode(StackMode::ABOVE));
        let _ = self.line.flush();
    }
}

/// The screen the popup belongs on.
fn here() -> Option<Screen> {
    let (whole, work) = x()?.room(anchor())?;
    let edges = |it: Edges| screen::RECT { left: it.0, top: it.1, right: it.2, bottom: it.3 };
    Some(Screen { work: edges(work), whole: edges(whole), gap: GAP, room: 0 })
}

/// Against the bar its icon is in, and right above or below the icon. All of it stays on the screen. Before anyone pressed the icon it's
/// in the corner where the bar most likely has it.
fn aim(screen: &Screen, at: Option<(i32, i32)>) -> Aim {
    let above = screen.work.top > screen.whole.top && screen.work.bottom == screen.whole.bottom;
    screen.aim(Some(at.unwrap_or((screen.work.right, if above { screen.whole.top } else { screen.whole.bottom }))))
}

pub fn stand() -> Option<(Screen, Aim)> {
    let screen = here()?;
    let aim = aim(&screen, anchor());
    Some((screen, aim))
}

pub fn free() -> Option<i32> {
    stand().map(|(screen, aim)| screen.free(&aim)).filter(|free| *free > 0)
}

pub fn pointer_at() -> Option<(i32, i32)> {
    x()?.pointer()
}

/// The window's size and its picture go to the screen together there.
pub fn between_pictures() {}

// ------------------------------------------------------------ the window

#[derive(Clone, Copy)]
pub struct Window;

impl Window {
    pub fn of(cc: &eframe::CreationContext<'_>) -> Self {
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};
        let id = match cc.window_handle().map(|h| h.as_raw()) {
            Ok(RawWindowHandle::Xlib(h)) => h.window as u32,
            Ok(RawWindowHandle::Xcb(h)) => h.window.get(),
            _ => 0,
        };
        ID.store(id, Relaxed);
        let _ = CTX.set(cc.egui_ctx.clone());
        VISIBLE.store(true, Relaxed);
        Self.tell_bar();
        Self
    }

    pub fn visible(self) -> bool {
        VISIBLE.load(Relaxed)
    }

    /// Whether it's been closed for a moment. Nothing in it has to go on moving then, while a code that runs out would ask for
    /// picture after picture.
    pub fn rests(self) -> bool {
        !self.visible() && HIDDEN_AT.lock().unwrap().is_some_and(|since| since.elapsed() > Duration::from_secs(1))
    }

    pub fn hide(self) {
        if VISIBLE.swap(false, Relaxed) {
            *HIDDEN_AT.lock().unwrap() = Some(Instant::now());
        }
        command(ViewportCommand::Visible(false));
    }

    /// The first picture brings the window up by itself, and then this puts it away.
    pub fn hide_once_drawn(self) {
        self.hide();
    }

    /// Nothing on Linux keeps one window out of pictures.
    pub fn hide_from_capture(self, on: bool) -> bool {
        !on
    }

    pub fn over(self, dialog: rfd::FileDialog) -> rfd::FileDialog {
        dialog
    }

    pub fn close_dialog(self) {}

    pub fn spread(self) {
        SPREAD.store(true, Relaxed);
        CENTRED.store(false, Relaxed);
        *WANTED.lock().unwrap() = None;
        self.show();
    }

    pub fn centre(self, (w, h): (i32, i32)) {
        if CENTRED.swap(true, Relaxed) {
            return;
        }
        let Some((_, free)) = x().and_then(|x| x.room(x.pointer())) else { return };
        self.keep(((free.0 + free.2 - w) / 2, (free.1 + free.3 - h) / 2));
    }

    pub fn show(self) {
        VISIBLE.store(true, Relaxed);
        command(ViewportCommand::Visible(true));
        self.tell_bar();
    }

    /// What kind of window it is. Whoever looks after the windows only listens about those that are there, which takes a moment, and a
    /// longer one at the start.
    fn tell_bar(self) {
        if let Some(x) = x() {
            x.ordinary(SPREAD.load(Relaxed));
        }
        std::thread::spawn(move || {
            for wait in [30, 120, 600] {
                std::thread::sleep(Duration::from_millis(wait));
                if let Some(x) = x().filter(|_| self.visible()) {
                    x.ordinary(SPREAD.load(Relaxed));
                    if wait < 600 {
                        x.front();
                    }
                }
            }
        });
    }

    pub fn place(self, size: Option<(i32, i32)>) {
        let Some(size) = size.filter(|_| self.visible()) else { return };
        let Some((screen, aim)) = stand() else { return };
        self.keep(screen.put(&aim, size));
    }

    /// Puts it there. Its new size comes a moment later, and until then it may be held elsewhere, so that's looked at for a while.
    fn keep(self, at: (i32, i32)) {
        let mut wanted = WANTED.lock().unwrap();
        if wanted.is_some_and(|(old, _)| old == at) {
            return;
        }
        let began = Instant::now();
        *wanted = Some((at, began));
        drop(wanted);
        if let Some(x) = x() {
            x.put(at);
        }
        std::thread::spawn(move || {
            for _ in 0..8 {
                std::thread::sleep(Duration::from_millis(40));
                let Some(x) = x().filter(|_| *WANTED.lock().unwrap() == Some((at, began))) else { return };
                if x.place_of().is_some_and(|now| now != at) {
                    x.put(at);
                }
            }
        });
    }
}

pub fn is_open() -> bool {
    VISIBLE.load(Relaxed)
}

pub fn anchor() -> Option<(i32, i32)> {
    *ANCHOR.lock().unwrap()
}

pub fn set_anchor(at: Option<(i32, i32)>) {
    *ANCHOR.lock().unwrap() = at;
}

fn open(event: Event) {
    SPREAD.store(false, Relaxed);
    *WANTED.lock().unwrap() = None;
    Window.show();
    tell(event);
    tell(Event::Tick);
}

/// The icon or the keys: opens it, or puts it away if it's there.
fn toggle() {
    if is_aside() {
        return;
    }
    // The click may already have taken the focus, which closed it: that was the whole point of it.
    let just_closed = HIDDEN_AT.lock().unwrap().is_some_and(|at| at.elapsed() < Duration::from_millis(300));
    if (is_open() && !SPREAD.load(Relaxed)) || just_closed {
        Window.hide();
        tell(Event::Closed);
    } else {
        open(Event::Opened);
    }
}

fn to_settings() {
    open(Event::Opened);
    tell(Event::Settings);
}

// ------------------------------------------------------------ the icon

struct Tray;

/// Where it was pressed. Some bars don't say, and then it's where the pointer is.
fn beside(x_: i32, y: i32) {
    set_anchor(Some((x_, y)).filter(|at| *at != (0, 0)).or_else(|| x()?.pointer()));
}

impl ksni::Tray for Tray {
    fn id(&self) -> String {
        NAME.to_lowercase()
    }
    fn title(&self) -> String {
        NAME.into()
    }
    fn icon_pixmap(&self) -> Vec<ksni::Icon> {
        static ICONS: [OnceLock<Vec<ksni::Icon>>; 2] = [OnceLock::new(), OnceLock::new()];
        let dotted = DOT.load(Relaxed);
        ICONS[usize::from(dotted)].get_or_init(|| {
            let Ok(picture) = image::load_from_memory(include_bytes!("../assets/icon.png")) else { return Vec::new() };
            [22_usize, 32, 48].map(|size| {
                let small = picture.resize_exact(size as u32, size as u32, image::imageops::FilterType::Lanczos3).to_rgba8();
                let mut picture = super::Picture { size, dots: small.into_raw() };
                if dotted {
                    crate::app::notice::dot(&mut picture);
                }
                let data = picture.dots.chunks_exact(4).flat_map(|dot| [dot[3], dot[0], dot[1], dot[2]]).collect();
                ksni::Icon { width: size as i32, height: size as i32, data }
            }).into()
        }).clone()
    }
    fn tool_tip(&self) -> ksni::ToolTip {
        ksni::ToolTip { title: NAME.into(), ..Default::default() }
    }
    fn activate(&mut self, x: i32, y: i32, _: Option<String>) {
        beside(x, y);
        toggle();
    }
    fn secondary_activate(&mut self, x: i32, y: i32, _: Option<String>) {
        beside(x, y);
        to_settings();
    }
    fn menu(&self) -> Vec<ksni::MenuItem<Self>> {
        use ksni::menu::StandardItem;
        let item = |label: &str, what: fn()| StandardItem { label: label.into(), activate: Box::new(move |_: &mut Self, _| what()), ..Default::default() }.into();
        vec![item(&format!("Open {NAME}"), || open(Event::Opened)), item("Settings", to_settings), ksni::MenuItem::Separator, item("Quit", || tell(Event::Quit))]
    }
}

static TRAY: Mutex<Option<Handle<Tray>>> = Mutex::new(None);

fn show_icon() {
    match Tray.assume_sni_available(true).spawn() {
        Ok(handle) => *TRAY.lock().unwrap() = Some(handle),
        Err(why) => eprintln!("{NAME} has no icon in the bar: {why}"),
    }
}

pub fn start_shell(_: Window, heard: impl Fn(Event) + Send + Sync + 'static) -> bool {
    let _ = TELL.set(Box::new(heard));
    std::thread::spawn(show_icon);
    std::thread::spawn(hear_others);
    std::thread::spawn(hear_keys);
    std::thread::spawn(hear_sleep);
    std::thread::spawn(hear_lock);
    std::thread::spawn(|| {
        loop {
            let wait = *NEXT.lock().unwrap();
            std::thread::sleep(wait.max(Duration::from_secs(1)));
            tell(Event::Tick);
        }
    });
    true
}

static NEXT: Mutex<Duration> = Mutex::new(Duration::from_secs(60));

/// How long until the app has to look whether it's time to lock.
pub fn rest(time: Duration) {
    *NEXT.lock().unwrap() = time;
}

pub fn remove_icon() {
    if let Some(handle) = TRAY.lock().unwrap().take() {
        handle.shutdown().wait();
    }
}

// ------------------------------------------------------------ locking along

fn locked() {
    tell(Event::Locked);
    forget_copied();
    Window.hide();
    tell(Event::Tick);
}

/// Locks before the computer sleeps: it's asked to wait a moment for that.
fn hear_sleep() {
    let heard = || -> zbus::Result<()> {
        const AT: (&str, &str, &str) = ("org.freedesktop.login1", "/org/freedesktop/login1", "org.freedesktop.login1.Manager");
        let line = zbus::blocking::Connection::system()?;
        let manager = zbus::blocking::Proxy::new(&line, AT.0, AT.1, AT.2)?;
        let hold = || manager.call::<_, _, zbus::zvariant::OwnedFd>("Inhibit", &("sleep", NAME, "Locks first", "delay")).ok();
        let own = manager.call::<_, _, zbus::zvariant::OwnedObjectPath>("GetSessionByPID", &(std::process::id(),)).ok();
        let rule = zbus::MatchRule::builder().msg_type(zbus::message::Type::Signal).sender(AT.0)?.build();
        let mut held = hold();
        for message in zbus::blocking::MessageIterator::for_match_rule(rule, &line, None)? {
            let message = message?;
            let header = message.header();
            match header.member().map(|name| name.as_str()) {
                Some("PrepareForSleep") if message.body().deserialize::<bool>()? => {
                    locked();
                    std::thread::sleep(Duration::from_millis(300));
                    held = None;
                }
                Some("PrepareForSleep") => held = hold(),
                // If it isn't known which session is this one, any of them will do: locking once too often does no harm.
                Some("Lock") if own.as_ref().is_none_or(|own| header.path().is_some_and(|path| path.as_str() == own.as_str())) => locked(),
                _ => {}
            }
        }
        drop(held);
        Ok(())
    };
    if let Err(why) = heard() {
        eprintln!("{NAME} won't hear when the computer sleeps: {why}");
    }
}

/// Most desktops say on a line of their own that the screen was locked.
fn hear_lock() {
    let heard = || -> zbus::Result<()> {
        let line = zbus::blocking::Connection::session()?;
        let rule = zbus::MatchRule::builder().msg_type(zbus::message::Type::Signal).member("ActiveChanged")?.build();
        for message in zbus::blocking::MessageIterator::for_match_rule(rule, &line, None)? {
            let message = message?;
            let saver = message.header().interface().is_some_and(|name| name.as_str().ends_with(".ScreenSaver"));
            if saver && message.body().deserialize::<bool>().unwrap_or(false) {
                locked();
            }
        }
        Ok(())
    };
    if let Err(why) = heard() {
        eprintln!("{NAME} won't hear when the screen is locked: {why}");
    }
}

// ------------------------------------------------------------ the keys

static KEYS: Mutex<Option<(u16, u8)>> = Mutex::new(None);
static HAS_KEYS: AtomicBool = AtomicBool::new(true);

fn held_and_sign(shortcut: Shortcut) -> Option<(u8, u32)> {
    const BOTH: u8 = super::CTRL | super::ALT;
    Some(match shortcut {
        Shortcut::CtrlAlt2 => (BOTH, u32::from(b'2')),
        Shortcut::CtrlAltS => (BOTH, u32::from(b's')),
        Shortcut::CtrlAltSpace => (BOTH, u32::from(b' ')),
        Shortcut::CtrlShiftSpace => (super::CTRL | super::SHIFT, u32::from(b' ')),
        Shortcut::AltBacktick => (super::ALT, u32::from(b'`')),
        Shortcut::Own(held, key @ 0x70..=0x7B) => (held, 0xFFBE + u32::from(key - 0x70)),
        Shortcut::Own(held, key) => (held, u32::from(key.to_ascii_lowercase())),
        Shortcut::Off => return None,
    })
}

/// With Caps Lock and Num Lock, which count as keys that are held.
fn with_locks(held: u8) -> [ModMask; 4] {
    let mut mask = ModMask::from(0u16);
    for (one, its) in [(super::CTRL, ModMask::CONTROL), (super::ALT, ModMask::M1), (super::SHIFT, ModMask::SHIFT)] {
        if held & one != 0 {
            mask |= its;
        }
    }
    [mask, mask | ModMask::LOCK, mask | ModMask::M2, mask | ModMask::LOCK | ModMask::M2]
}

/// False if another program has them.
pub fn set_shortcut(to: Shortcut) -> bool {
    let Some(x) = x() else { return false };
    let wanted = held_and_sign(to).and_then(|(held, sign)| {
        let (first, last) = (x.line.setup().min_keycode, x.line.setup().max_keycode);
        let map = x.line.get_keyboard_mapping(first, last - first + 1).ok()?.reply().ok()?;
        let many = usize::from(map.keysyms_per_keycode.max(1));
        let at = map.keysyms.chunks(many).position(|signs| signs.iter().take(2).any(|one| *one == sign))?;
        Some((u16::from(first) + at as u16, held))
    });
    let mut keys = KEYS.lock().unwrap();
    if wanted == *keys {
        return wanted.is_some() || to == Shortcut::Off;
    }
    let take = |(key, held): (u16, u8)| with_locks(held).into_iter().all(|mask| x.line.grab_key(true, x.root, mask, key as u8, GrabMode::ASYNC, GrabMode::ASYNC).is_ok_and(|asked| asked.check().is_ok()));
    let give = |(key, held): (u16, u8)| with_locks(held).into_iter().for_each(|mask| { let _ = x.line.ungrab_key(key as u8, x.root, mask).map(|asked| asked.check()); });
    let works = match wanted {
        Some(wanted) => take(wanted) || { give(wanted); false },
        None => to == Shortcut::Off,
    };
    if works {
        if let Some(old) = keys.take() {
            give(old);
        }
        *keys = wanted;
    }
    HAS_KEYS.store(works || keys.is_some(), Relaxed);
    works
}

pub fn shortcut_works() -> bool {
    HAS_KEYS.load(Relaxed)
}

/// X11 tells AltGr from Ctrl and Alt, so no shortcut takes a letter away.
pub fn writes(_: Shortcut) -> Option<char> {
    None
}

fn hear_keys() {
    let Some(x) = x() else { return };
    while let Ok(event) = x.line.wait_for_event() {
        if matches!(event, XEvent::KeyPress(_)) {
            toggle();
        }
    }
}

// ------------------------------------------------------------ one at a time

/// A folder only this person can look into.
fn meeting_place() -> PathBuf {
    std::env::var_os("XDG_RUNTIME_DIR").map(PathBuf::from).filter(|folder| folder.is_dir()).unwrap_or_else(super::data_folder)
}

fn line_to_it() -> PathBuf {
    meeting_place().join("stash.sock")
}

static ONLY: Mutex<Option<std::fs::File>> = Mutex::new(None);

fn alone() -> Option<std::fs::File> {
    let _ = std::fs::create_dir_all(meeting_place());
    let file = std::fs::File::options().create(true).truncate(false).write(true).open(meeting_place().join("stash.lock")).ok()?;
    file.try_lock().ok()?;
    Some(file)
}

fn say(what: &[u8]) -> bool {
    UnixStream::connect(line_to_it()).and_then(|mut line| line.write_all(what)).is_ok()
}

/// False if it's already running, in which case its popup has been opened, unless this was a quiet start. So `stash` can be put on any
/// key in the desktop's own settings, which is the way on Wayland.
pub fn first_instance(quietly: bool) -> bool {
    for _ in 0..50 {
        if let Some(file) = alone() {
            *ONLY.lock().unwrap() = Some(file);
            wait_for_screen();
            return true;
        }
        if quietly || say(b"open") {
            return false;
        }
        std::thread::sleep(Duration::from_millis(100));
    }
    false
}

pub fn quit_running() -> bool {
    if alone().is_some() {
        return true;
    }
    say(b"quit");
    (0..50).any(|_| {
        std::thread::sleep(Duration::from_millis(100));
        alone().is_some()
    })
}

fn hear_others() {
    let path = line_to_it();
    // Left behind by one that was stopped: this is the only one that runs.
    let _ = std::fs::remove_file(&path);
    let Ok(door) = UnixListener::bind(&path) else { return };
    let _ = std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o600));
    for line in door.incoming().flatten() {
        let _ = line.set_read_timeout(Some(Duration::from_millis(500)));
        let mut said = [0; 4];
        if (&line).read_exact(&mut said).is_ok() {
            match &said {
                b"open" => toggle(),
                b"quit" => tell(Event::Quit),
                _ => {}
            }
        }
    }
}

// ------------------------------------------------------------ the clipboard

/// What's copied is only there as long as the program it's from holds on to it. So this one is kept, and never handed to another program
/// that would keep a password for longer.
static BOARD: Mutex<Option<Clipboard>> = Mutex::new(None);
static COPIED: Mutex<Option<(Zeroizing<String>, Instant)>> = Mutex::new(None);

fn with_board<T>(what: impl FnOnce(&mut Clipboard) -> Result<T, arboard::Error>) -> Result<T, String> {
    let mut board = BOARD.lock().unwrap();
    if board.is_none() {
        *board = Some(Clipboard::new().map_err(|why| why.to_string())?);
    }
    what(board.as_mut().unwrap()).map_err(|why| why.to_string())
}

pub fn copy_text(text: &str) -> Result<(), String> {
    with_board(|board| board.set_text(text))
}

pub fn copy_secret(secret: &str, seconds: u64) -> Result<(), String> {
    let when = Instant::now();
    with_board(|board| board.set().exclude_from_history().text(secret))?;
    *COPIED.lock().unwrap() = Some((Zeroizing::new(secret.to_owned()), when));
    std::thread::spawn(move || {
        std::thread::sleep(Duration::from_secs(seconds));
        let latest = || COPIED.lock().unwrap().as_ref().is_some_and(|(_, at)| *at == when);
        // Another program may keep it busy.
        while latest() && !forget_copied() {
            std::thread::sleep(Duration::from_secs(1));
        }
    });
    Ok(())
}

pub fn holds_secret() -> bool {
    COPIED.lock().unwrap().is_some()
}

/// Clears the clipboard if the last secret is still on it. False if that didn't work.
pub fn forget_copied() -> bool {
    let mut copied = COPIED.lock().unwrap();
    let Some((secret, _)) = copied.as_ref() else { return true };
    let gone = with_board(|board| match board.get_text().map(Zeroizing::new) {
        Ok(text) if text.as_str() != secret.as_str() => Ok(()),
        // It's ours, or there's no telling.
        Ok(_) | Err(arboard::Error::ClipboardOccupied) => board.clear(),
        Err(_) => Ok(()),
    });
    if gone.is_ok() {
        *copied = None;
    }
    gone.is_ok()
}

pub fn forget_at_last() {
    forget_copied();
}

// ------------------------------------------------------------ starting along

fn entry() -> Option<PathBuf> {
    let settings = std::env::var_os("XDG_CONFIG_HOME").map(PathBuf::from).or_else(|| Some(PathBuf::from(std::env::var_os("HOME")?).join(".config")))?;
    Some(settings.join("autostart").join("stash.desktop"))
}

pub fn starts_with_windows() -> bool {
    entry().and_then(|entry| std::fs::read_to_string(entry).ok()).is_some_and(|text| !text.lines().any(|line| line.trim() == "Hidden=true"))
}

/// As the desktop wants a program's path written down.
fn quoted(path: &str) -> String {
    let mut all = String::from("\"");
    for letter in path.chars() {
        match letter {
            '"' | '`' | '$' | '\\' => all.extend(['\\', '\\', letter]),
            '%' => all.push_str("%%"),
            _ => all.push(letter),
        }
    }
    all + "\""
}

pub fn set_starts_with_windows(on: bool) -> Result<(), String> {
    let entry = entry().ok_or("There's no folder for that.")?;
    if !on {
        return if entry.exists() { std::fs::remove_file(entry).map_err(|why| why.to_string()) } else { Ok(()) };
    }
    let program = std::env::var_os("APPIMAGE").map(PathBuf::from).or_else(|| stash::store::own_program().map(PathBuf::from)).ok_or("The program can't be found.")?;
    let program = program.to_str().filter(|path| !path.contains('\n')).ok_or("The program is in a folder with an unusual name.")?;
    let text = format!("[Desktop Entry]\nType=Application\nName={NAME}\nExec={} --minimized\nTerminal=false\n", quoted(program));
    std::fs::create_dir_all(entry.parent().unwrap()).and_then(|()| std::fs::write(&entry, text)).map_err(|why| why.to_string())
}

// ------------------------------------------------------------ and the rest

/// No other program of this person may look into this one's memory, and if it falls over nothing of it is written down.
pub fn harden() {
    let none = libc::rlimit { rlim_cur: 0, rlim_max: 0 };
    unsafe {
        libc::setrlimit(libc::RLIMIT_CORE, &none);
        libc::prctl(libc::PR_SET_DUMPABLE, 0, 0, 0, 0);
    }
}

pub fn alert(text: &str) {
    eprintln!("{text}");
    let shown = |program: &str, before: &[&str]| Command::new(program).args(before).arg(text).status().is_ok();
    let _ = shown("zenity", &["--error", "--no-markup", "--text"]) || shown("kdialog", &["--error"]);
}

fn give(what: &std::ffi::OsStr) -> bool {
    let Ok(mut child) = Command::new("xdg-open").arg(what).stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null()).spawn() else { return false };
    std::thread::spawn(move || child.wait());
    true
}

pub fn show_folder(folder: &Path) {
    give(folder.as_os_str());
}

pub fn open_page(page: &str) -> Result<(), String> {
    if stash::site::page(page).as_deref() != Some(page) {
        return Err("That isn't a web address that can be opened.".into());
    }
    if give(page.as_ref()) { Ok(()) } else { Err("No browser could be opened.".into()) }
}

pub fn write_to(address: &str) -> Result<(), String> {
    if !stash::site::letter(address) {
        return Err("That isn't an address to write to.".into());
    }
    if give(address.as_ref()) { Ok(()) } else { Err("No mail program could be opened.".into()) }
}

pub fn ahead_of_utc(unix_seconds: u64) -> i64 {
    let mut there: libc::tm = unsafe { std::mem::zeroed() };
    let when = unix_seconds as libc::time_t;
    if unsafe { libc::localtime_r(&when, &mut there) }.is_null() { 0 } else { there.tm_gmtoff }
}

/// The computer's own number isn't for others to know, so this is only something made from it.
pub fn this_pc() -> (String, String) {
    use sha2::{Digest, Sha256};
    let number = std::fs::read_to_string("/etc/machine-id").unwrap_or_default();
    let id = if number.trim().is_empty() { String::new() } else { Sha256::digest(format!("{NAME}:{}", number.trim()))[..16].iter().map(|byte| format!("{byte:02x}")).collect() };
    (id, std::fs::read_to_string("/etc/hostname").unwrap_or_default().trim().to_owned())
}

pub fn google_drive() -> Option<PathBuf> {
    None
}

pub fn play(file: &'static [u8]) {
    static PLAYER: OnceLock<mpsc::Sender<&'static [u8]>> = OnceLock::new();
    let player = PLAYER.get_or_init(|| {
        let (send, receive) = mpsc::channel::<&'static [u8]>();
        std::thread::spawn(move || {
            while let Ok(file) = receive.recv() {
                let Ok(mut child) = Command::new("aplay").args(["-q", "-"]).stdin(Stdio::piped()).stderr(Stdio::null()).spawn() else { continue };
                let _ = child.stdin.take().map(|mut to| to.write_all(file));
                let _ = child.wait();
            }
        });
        send
    });
    let _ = player.send(file);
}

/// Gnome and those after it have a switch for animations.
pub fn wants_calm() -> bool {
    static CALM: OnceLock<bool> = OnceLock::new();
    *CALM.get_or_init(|| Command::new("gsettings").args(["get", "org.gnome.desktop.interface", "enable-animations"]).stderr(Stdio::null()).output().is_ok_and(|said| said.stdout.starts_with(b"false")))
}

/// Every screen as one picture, held only in memory. On Wayland only the desktop itself can take one, and that comes as a file: it's read
/// and gone at once.
pub fn capture_screen() -> Result<image::GrayImage, String> {
    const NO: &str = "The screen couldn’t be read";
    if std::env::var_os("WAYLAND_DISPLAY").is_some() {
        let file = shot().ok().flatten().ok_or(NO)?;
        let picture = image::open(&file);
        let _ = std::fs::remove_file(&file);
        return picture.map(|picture| picture.to_luma8()).map_err(|_| NO.into());
    }
    let x = x().ok_or(NO)?;
    let whole = x.line.get_geometry(x.root).ok().and_then(|asked| asked.reply().ok()).ok_or(NO)?;
    let (wide, high) = (whole.width, whole.height);
    let mut dots = x.line.get_image(ImageFormat::Z_PIXMAP, x.root, 0, 0, wide, high, !0).ok().and_then(|asked| asked.reply().ok()).ok_or(NO)?.data;
    let grey = dots.chunks_exact(4).map(|dot| ((u32::from(dot[2]) * 77 + u32::from(dot[1]) * 150 + u32::from(dot[0]) * 29) >> 8) as u8).collect();
    dots.zeroize();
    image::GrayImage::from_raw(wide.into(), high.into(), grey).ok_or_else(|| "This screen shows too few colours for that".into())
}

/// The desktop's own picture of all screens. Some ask whether that's alright.
fn shot() -> zbus::Result<Option<PathBuf>> {
    const AT: (&str, &str) = ("org.freedesktop.portal.Desktop", "/org/freedesktop/portal/desktop");
    let bus = zbus::blocking::Connection::session()?;
    let own = bus.unique_name().map(|name| name.trim_start_matches(':').replace('.', "_")).unwrap_or_default();
    let token = format!("stash{}", std::process::id());
    // Listening begins first, as the answer could come at once.
    let answer = zbus::blocking::Proxy::new(&bus, AT.0, format!("{}/request/{own}/{token}", AT.1), "org.freedesktop.portal.Request")?;
    let mut answers = answer.receive_signal("Response")?;
    let options: HashMap<&str, Value> = HashMap::from([("handle_token", token.into()), ("interactive", false.into())]);
    bus.call_method(Some(AT.0), AT.1, Some("org.freedesktop.portal.Screenshot"), "Screenshot", &("", options))?;
    let Some(answer) = answers.next() else { return Ok(None) };
    let body = answer.body();
    let (end, mut results): (u32, HashMap<String, OwnedValue>) = body.deserialize()?;
    let at = results.remove("uri").filter(|_| end == 0).and_then(|at| String::try_from(at).ok());
    Ok(at.as_deref().and_then(|at| at.strip_prefix("file://")).map(plain))
}

/// An address says "%20" where the name has a space.
fn plain(address: &str) -> PathBuf {
    use std::os::unix::ffi::OsStringExt;
    let mut bytes = Vec::new();
    let mut rest = address.as_bytes();
    while let Some((first, after)) = rest.split_first() {
        let code = after.get(..2).filter(|_| *first == b'%').and_then(|code| u8::from_str_radix(std::str::from_utf8(code).ok()?, 16).ok());
        bytes.push(code.unwrap_or(*first));
        rest = if code.is_some() { &after[2..] } else { after };
    }
    std::ffi::OsString::from_vec(bytes).into()
}

/// So that only this person on this computer can open it again, with what the desktop's keyring holds.
pub fn protect(open: &[u8]) -> Option<Zeroizing<Vec<u8>>> {
    guard::lock(b"stash", open).map(Zeroizing::new)
}
pub fn unprotect(sealed: &[u8]) -> Option<Zeroizing<Vec<u8>>> {
    guard::unlock(b"stash", sealed)
}
pub fn fill(_: Order, done: impl FnOnce(Result<(), Why>) + Send + 'static) {
    done(Err(Why::Failed));
}
pub fn set_fills(_: bool) {}
pub fn seen() -> Option<Seen> {
    None
}
pub fn settle_at(_: Option<Edges>) {}

static DOT: AtomicBool = AtomicBool::new(false);
/// Whether the icon has a dot, for a new version.
pub fn set_dot(on: bool) {
    if DOT.swap(on, Relaxed) != on {
        // Not from here: the bar may be asking for the old one just now.
        std::thread::spawn(|| {
            if let Some(handle) = TRAY.lock().unwrap().as_ref() {
                handle.update(|_| {});
            }
        });
    }
}

static ASIDE: AtomicBool = AtomicBool::new(false);
/// The keys that open the popup, for when they're taken up again.
static HAD: Mutex<Option<(u16, u8)>> = Mutex::new(None);

fn all_masks(keys: (u16, u8), grab: bool) {
    let Some(x) = x() else { return };
    for mask in with_locks(keys.1) {
        let _ = if grab { x.line.grab_key(true, x.root, mask, keys.0 as u8, GrabMode::ASYNC, GrabMode::ASYNC).map(|asked| asked.check()) } else { x.line.ungrab_key(keys.0 as u8, x.root, mask).map(|asked| asked.check()) };
    }
}

/// Lets go of all that only one copy can have, for a new version that's about to start: the icon, the keys, and being the only one.
/// Nothing should be written to the app's files from here on, see `is_aside`.
pub fn step_aside() {
    ASIDE.store(true, Relaxed);
    if is_open() {
        Window.hide();
    }
    let keys = KEYS.lock().unwrap().take();
    if let Some(keys) = keys {
        all_masks(keys, false);
    }
    *HAD.lock().unwrap() = keys;
    remove_icon();
    *ONLY.lock().unwrap() = None;
}

/// The new version didn't start, so this one goes on. `open` brings the popup back for whoever had it open.
pub fn come_back(open_again: bool) {
    *ONLY.lock().unwrap() = alone();
    ASIDE.store(false, Relaxed);
    show_icon();
    if let Some(keys) = HAD.lock().unwrap().take() {
        all_masks(keys, true);
        *KEYS.lock().unwrap() = Some(keys);
    }
    // The other one may have taken the door.
    std::thread::spawn(hear_others);
    if open_again && !is_open() {
        open(Event::Opened);
    }
}

/// Whether a new version is taking over just now. The files are its own then.
pub fn is_aside() -> bool {
    ASIDE.load(Relaxed)
}

/// Whether something fills the whole screen. What was copied here is wiped before Stash goes, so that's no reason to wait.
pub fn is_needed() -> bool {
    let Some(x) = x() else { return false };
    let front = x.numbers(x.root, "_NET_ACTIVE_WINDOW").and_then(|front| front.first().copied()).filter(|id| *id != 0);
    front.and_then(|front| x.numbers(front, "_NET_WM_STATE")).zip(x.atom("_NET_WM_STATE_FULLSCREEN")).is_some_and(|(all, filled)| all.contains(&filled))
}
pub fn leave() -> ! {
    std::process::exit(0)
}
pub fn watch() {}
pub fn has_focus() {}
pub fn right_click_settings(_: bool) {}
pub fn left_menu() {}
pub fn say_free(_: bool) -> bool {
    true
}
pub fn follow_move() {}
pub fn forget_old_name(_: &str) -> bool {
    false
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn it_goes_against_the_bar_its_icon_is_in() {
        let edges = |it: Edges| screen::RECT { left: it.0, top: it.1, right: it.2, bottom: it.3 };
        let against = |size, at, whole: Edges, work: Edges| {
            let screen = Screen { work: edges(work), whole: edges(whole), gap: GAP, room: 0 };
            screen.put(&aim(&screen, at), size)
        };
        let (size, screen) = ((304, 400), (0, 0, 1920, 1080));
        assert_eq!(against(size, Some((1700, 1060)), screen, (0, 0, 1920, 1040)), (1548, 632));
        assert_eq!(against(size, Some((1900, 10)), screen, (0, 30, 1920, 1080)), (1608, 38));
        // Opened with the keys before anyone pressed the icon.
        assert_eq!(against(size, None, screen, (0, 30, 1920, 1080)), (1608, 38));
        assert_eq!(against(size, None, screen, (0, 0, 1920, 1040)), (1608, 632));
        // On a screen to the left, and one that's too low for it.
        assert_eq!(against(size, Some((-1900, 1060)), (-1920, 0, 0, 1080), (-1920, 0, 0, 1040)), (-1912, 632));
        assert_eq!(against(size, None, (0, 0, 800, 300), (0, 0, 800, 270)), (488, 0));
    }

    #[test]
    fn an_address_leads_to_its_file() {
        assert_eq!(plain("/home/sam/My%20pictures/50%.png"), PathBuf::from("/home/sam/My pictures/50%.png"));
    }

    #[test]
    fn a_path_is_written_down_so_that_it_starts_that_and_nothing_else() {
        assert_eq!(quoted("/home/sam/My apps/stash"), "\"/home/sam/My apps/stash\"");
        assert_eq!(quoted("/a$b%c\"d"), "\"/a\\\\$b%%c\\\\\"d\"");
    }

    #[test]
    fn every_shortcut_has_a_key() {
        for shortcut in Shortcut::ALL {
            assert_eq!(held_and_sign(shortcut).is_none(), shortcut == Shortcut::Off);
        }
        assert_eq!(held_and_sign(Shortcut::Own(super::super::CTRL | super::super::ALT, 0x7B)), Some((3, 0xFFC9)));
    }
}
