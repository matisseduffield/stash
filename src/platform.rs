//! The few things only the operating system can do. Outside Windows most of them politely decline.

use serde::{Deserialize, Serialize};
use stash::NAME;
use std::path::PathBuf;

/// The keys that open the popup from anywhere. These few, as most others mean something in one program or another.
#[derive(Clone, Copy, Debug, Default, PartialEq, Serialize, Deserialize)]
pub enum Shortcut {
    #[default]
    CtrlAlt2,
    CtrlAltS,
    CtrlAltSpace,
    CtrlShiftSpace,
    AltBacktick,
    Off,
}

impl Shortcut {
    pub const ALL: [Self; 6] = [Self::CtrlAlt2, Self::CtrlAltS, Self::CtrlAltSpace, Self::CtrlShiftSpace, Self::AltBacktick, Self::Off];

    /// The others are only offered to those who ask for more.
    pub fn is_usual(self) -> bool {
        !matches!(self, Self::CtrlAltSpace | Self::AltBacktick)
    }

    pub fn keys(self) -> &'static [&'static str] {
        match self {
            Self::CtrlAlt2 => &["Ctrl", "Alt", "2"],
            Self::CtrlAltS => &["Ctrl", "Alt", "S"],
            Self::CtrlAltSpace => &["Ctrl", "Alt", "Space"],
            Self::CtrlShiftSpace => &["Ctrl", "Shift", "Space"],
            Self::AltBacktick => &["Alt", "`"],
            Self::Off => &[],
        }
    }
}

/// `STORE_DIR` overrides the folder, for a portable copy or for testing.
pub fn data_folder() -> PathBuf {
    if let Some(folder) = std::env::var_os("STORE_DIR") {
        return folder.into();
    }
    let home = |name, below: &str| std::env::var_os(name).map(|home| PathBuf::from(home).join(below));
    let base = if cfg!(windows) {
        home("APPDATA", "").or_else(|| home("USERPROFILE", "AppData\\Roaming"))
    } else {
        home("XDG_DATA_HOME", "").or_else(|| home("HOME", ".local/share"))
    };
    base.unwrap_or_else(|| ".".into()).join(NAME)
}

/// Copies something that isn't secret, such as a username.
pub fn copy_text(text: &str) -> Result<(), String> {
    arboard::Clipboard::new().and_then(|mut c| c.set_text(text)).map_err(|e| e.to_string())
}

#[cfg(windows)]
pub use windows::*;

#[cfg(windows)]
mod windows {
    use image::GrayImage;
    use std::{
        path::Path,
        ptr,
        sync::{
            Mutex, OnceLock,
            atomic::{AtomicBool, AtomicIsize, AtomicU32, AtomicU64, AtomicUsize, Ordering::Relaxed},
        },
        time::Duration,
    };
    use super::Shortcut;
    use stash::NAME;
    use windows_sys::Win32::{
        Foundation::{ERROR_ACCESS_DENIED, ERROR_ALREADY_EXISTS, FILETIME, GetLastError, GlobalFree, HWND, LPARAM, LRESULT, LocalFree, POINT, RECT, WPARAM},
        Graphics::{Dwm::*, Gdi::*},
        Security::Cryptography::*,
        System::{
            DataExchange::*, Diagnostics::Debug::*, ErrorReporting::*, LibraryLoader::*, Memory::*, Ole::CF_UNICODETEXT, Registry::*, RemoteDesktop::*,
            SystemInformation::GetTickCount64, Threading::*, Time::*,
        },
        UI::{HiDpi::*, Input::KeyboardAndMouse::*, Shell::*, WindowsAndMessaging::*},
    };
    use zeroize::Zeroizing;

    pub const CAN_SCAN: bool = true;
    pub const CAN_REMEMBER: bool = true;

    fn wide(text: &str) -> Vec<u16> {
        text.encode_utf16().chain([0]).collect()
    }

    /// What happened outside the window.
    #[derive(Clone, Copy, PartialEq)]
    pub enum Event {
        Opened,
        /// Windows was locked, went to sleep, or was handed to someone else.
        Locked,
        /// Now and then, also while the popup is hidden: see `rest`.
        Tick,
    }

    // Messages to the icon's window.
    const TRAY: u32 = WM_APP + 1;
    const OPEN: u32 = WM_APP + 2;
    const LATER: u32 = WM_APP + 3;
    const GONE: u32 = WM_APP + 4;
    const SHORTCUT: u32 = WM_APP + 5;
    // Its timers.
    const TICK: usize = 1;
    const UNCLOAK: usize = 2;
    const WIPE: usize = 3;
    /// Space between the popup and the bar, before scaling.
    const GAP: f32 = 8.0;

    /// Where the popup belongs: x of its icon, and the y its nearest edge keeps.
    static ANCHOR: Mutex<Option<(i32, i32)>> = Mutex::new(None);
    static HIDDEN_AT: AtomicU64 = AtomicU64::new(0);
    /// The settings are open: an ordinary window rather than the popup.
    static SPREAD: AtomicBool = AtomicBool::new(false);
    /// The settings have been put in the middle, and may be dragged from there.
    static CENTRED: AtomicBool = AtomicBool::new(false);
    static TRAY_WINDOW: AtomicIsize = AtomicIsize::new(0);
    // What the icon's window has managed to get from Windows so far.
    static HAS_ICON: AtomicBool = AtomicBool::new(false);
    static HAS_SHORTCUT: AtomicBool = AtomicBool::new(false);
    /// Which shortcut it should have, by its place among `Shortcut::ALL`.
    static SHORTCUT_WANTED: AtomicUsize = AtomicUsize::new(0);
    static HEARS_LOCK: AtomicBool = AtomicBool::new(false);
    /// When the app next wants a tick. Until then it's left asleep.
    static NEXT_TICK: AtomicU64 = AtomicU64::new(0);

    struct Shell {
        window: Window,
        tell: Box<dyn Fn(Event) + Send + Sync>,
        taskbar_created: u32,
    }
    static SHELL: OnceLock<Shell> = OnceLock::new();

    fn tray_window() -> HWND {
        TRAY_WINDOW.load(Relaxed) as HWND
    }

    fn tray_class() -> Vec<u16> {
        wide(&format!("{NAME}Tray"))
    }

    /// Starts one of the timers, or starts it over. Only the thread that owns the icon's window may, so it's asked to.
    fn later(timer: usize, milliseconds: isize) -> bool {
        !tray_window().is_null() && unsafe { PostMessageW(tray_window(), LATER, timer, milliseconds) } != 0
    }

    // ------------------------------------------------------------ being careful

    /// Before anything else: nothing gets loaded from next to the program or by old-style hooks, and a crash leaves
    /// no picture of the memory behind.
    pub fn harden() {
        unsafe {
            SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_SYSTEM32 | LOAD_LIBRARY_SEARCH_USER_DIRS);
            // Nothing from the network or from low-trust folders, and System32 first; no hook or AppInit libraries.
            // Graphics drivers don't mind these. They would mind stricter ones, such as no generated code.
            for (policy, flags) in [(ProcessImageLoadPolicy, 0b111u32), (ProcessExtensionPointDisablePolicy, 1)] {
                SetProcessMitigationPolicy(policy, (&raw const flags).cast(), 4);
            }
            WerSetFlags(WER_FAULT_REPORTING_FLAG_NOHEAP);
            SetUnhandledExceptionFilter(Some(crashed));
        }
        let usual = std::panic::take_hook();
        std::panic::set_hook(Box::new(move |info| {
            usual(info);
            wipe_after_crash();
        }));
    }

    /// Ends the program there and then, so there's no crash report either.
    unsafe extern "system" fn crashed(_: *const EXCEPTION_POINTERS) -> i32 {
        wipe_after_crash();
        1 // EXCEPTION_EXECUTE_HANDLER
    }

    /// For when there's no window to say it in.
    pub fn alert(text: &str) {
        unsafe { MessageBoxW(ptr::null_mut(), wide(text).as_ptr(), wide(NAME).as_ptr(), MB_ICONERROR | MB_SETFOREGROUND) };
    }

    // ------------------------------------------------------------ clipboard

    /// The secret on the clipboard, and when it has to go. Locked for as long as either is being changed.
    static COPIED: Mutex<Option<(Zeroizing<Vec<u16>>, u64)>> = Mutex::new(None);
    /// Windows counts every change of the clipboard; this is the count after ours.
    static COPY_NUMBER: AtomicU32 = AtomicU32::new(0);

    struct OpenClip;

    impl OpenClip {
        /// Another program may be using it for a moment.
        fn new() -> Option<Self> {
            (0..10).find_map(|attempt| {
                if attempt > 0 {
                    std::thread::sleep(Duration::from_millis(10));
                }
                (unsafe { OpenClipboard(ptr::null_mut()) } != 0).then_some(Self)
            })
        }

        fn put(&self, format: u32, data: &[u8]) -> bool {
            unsafe {
                let memory = GlobalAlloc(GMEM_MOVEABLE, data.len());
                let spot = GlobalLock(memory);
                if spot.is_null() {
                    return false;
                }
                ptr::copy_nonoverlapping(data.as_ptr(), spot.cast(), data.len());
                GlobalUnlock(memory);
                let taken = format != 0 && !SetClipboardData(format, memory).is_null();
                if !taken {
                    GlobalFree(memory);
                }
                taken
            }
        }

        /// Compared where it is, so no copies are left lying around.
        fn holds(&self, text: &[u16]) -> bool {
            unsafe {
                let memory = GetClipboardData(CF_UNICODETEXT.into());
                let spot = GlobalLock(memory).cast::<u16>();
                if spot.is_null() {
                    return false;
                }
                let same = GlobalSize(memory) >= size_of_val(text) && std::slice::from_raw_parts(spot, text.len()) == text;
                GlobalUnlock(memory);
                same
            }
        }
    }

    impl Drop for OpenClip {
        fn drop(&mut self) {
            unsafe { CloseClipboard() };
        }
    }

    /// Copies a password or code and wipes it again after a while, unless something else was copied since.
    /// It is kept out of clipboard history, cloud sync and programs that watch the clipboard.
    pub fn copy_secret(secret: &str, seconds: u64) -> Result<(), String> {
        // Given its room up front: growing would leave pieces behind.
        let mut text = Zeroizing::new(Vec::with_capacity(secret.len() + 1));
        text.extend(secret.encode_utf16().chain([0]));
        let mut copied = COPIED.lock().unwrap();
        let clip = OpenClip::new().ok_or("another program is using the clipboard.")?;
        unsafe { EmptyClipboard() };
        // The requests to keep it private go first. Without them the secret doesn't go on at all.
        let private = ["ExcludeClipboardContentFromMonitorProcessing", "CanIncludeInClipboardHistory", "CanUploadToCloudClipboard", "Clipboard Viewer Ignore"]
            .iter()
            .all(|name| clip.put(unsafe { RegisterClipboardFormatW(wide(name).as_ptr()) }, &0u32.to_ne_bytes()));
        let bytes = unsafe { std::slice::from_raw_parts(text.as_ptr().cast(), size_of_val(&text[..])) };
        if !private || !clip.put(CF_UNICODETEXT.into(), bytes) {
            unsafe { EmptyClipboard() };
            return Err("Windows didn't take it.".into());
        }
        drop(clip);
        COPY_NUMBER.store(unsafe { GetClipboardSequenceNumber() }, Relaxed);
        *copied = Some((text, unsafe { GetTickCount64() } + seconds * 1000));
        if !later(WIPE, 500) {
            std::thread::spawn(move || {
                std::thread::sleep(Duration::from_secs(seconds));
                forget_copied();
            });
        }
        Ok(())
    }

    /// Clears the clipboard if the last secret is still on it. False if another program kept it busy.
    pub fn forget_copied() -> bool {
        let mut copied = COPIED.lock().unwrap();
        let Some((text, _)) = &*copied else { return true };
        let Some(clip) = OpenClip::new() else { return false };
        if clip.holds(text) {
            unsafe { EmptyClipboard() };
        }
        *copied = None;
        COPY_NUMBER.store(0, Relaxed);
        true
    }

    /// Takes no locks and no memory, as either may be what went wrong.
    fn wipe_after_crash() {
        unsafe {
            let number = COPY_NUMBER.swap(0, Relaxed);
            if number != 0 && number == GetClipboardSequenceNumber() && OpenClipboard(ptr::null_mut()) != 0 {
                EmptyClipboard();
                CloseClipboard();
            }
        }
    }

    // ------------------------------------------------------------ the window

    /// A monitor: the part that the bar leaves free, all of it, and the gap to keep in its own pixels.
    struct Screen {
        work: RECT,
        whole: RECT,
        gap: i32,
    }

    impl Screen {
        fn at(x: i32, y: i32) -> Self {
            Self::of(unsafe { MonitorFromPoint(POINT { x, y }, MONITOR_DEFAULTTONEAREST) })
        }

        fn of(monitor: HMONITOR) -> Self {
            unsafe {
                let mut info: MONITORINFO = std::mem::zeroed();
                info.cbSize = size_of::<MONITORINFO>() as u32;
                GetMonitorInfoW(monitor, &mut info);
                let (mut dpi, mut same) = (96, 96);
                GetDpiForMonitor(monitor, MDT_EFFECTIVE_DPI, &mut dpi, &mut same);
                Self { work: info.rcWork, whole: info.rcMonitor, gap: (GAP * dpi as f32 / 96.0) as i32 }
            }
        }
    }

    /// The popup. The handle may cross threads.
    #[derive(Clone, Copy)]
    pub struct Window(isize);

    impl raw_window_handle::HasWindowHandle for Window {
        fn window_handle(&self) -> Result<raw_window_handle::WindowHandle<'_>, raw_window_handle::HandleError> {
            use raw_window_handle::*;
            let handle = Win32WindowHandle::new(std::num::NonZeroIsize::new(self.0).ok_or(HandleError::Unavailable)?);
            // It lives as long as the program.
            Ok(unsafe { WindowHandle::borrow_raw(handle.into()) })
        }
    }

    impl raw_window_handle::HasDisplayHandle for Window {
        fn display_handle(&self) -> Result<raw_window_handle::DisplayHandle<'_>, raw_window_handle::HandleError> {
            Ok(raw_window_handle::DisplayHandle::windows())
        }
    }

    impl Window {
        pub fn of(cc: &eframe::CreationContext<'_>) -> Self {
            use raw_window_handle::{HasWindowHandle, RawWindowHandle};
            let window = match cc.window_handle().map(|h| h.as_raw()) {
                Ok(RawWindowHandle::Win32(h)) => Self(h.hwnd.get()),
                _ => Self(0),
            };
            let round = DWMWCP_ROUND;
            unsafe { DwmSetWindowAttribute(window.hwnd(), DWMWA_WINDOW_CORNER_PREFERENCE as u32, (&raw const round).cast(), 4) };
            window
        }

        fn hwnd(self) -> HWND {
            self.0 as HWND
        }

        /// Open and on a screen. Before it's first used it is "visible" as well, but far off to the side.
        pub fn visible(self) -> bool {
            unsafe { IsWindowVisible(self.hwnd()) != 0 && !MonitorFromWindow(self.hwnd(), MONITOR_DEFAULTTONULL).is_null() }
        }

        pub fn hide(self) {
            if self.visible() {
                HIDDEN_AT.store(unsafe { GetTickCount64() }, Relaxed);
            }
            unsafe { ShowWindow(self.hwnd(), SW_HIDE) };
        }

        /// Started with Windows: it has to draw once, off to the side, before it can be put away.
        pub fn hide_once_drawn(self) {
            std::thread::spawn(move || {
                // A PC that's still starting up can take its time over the first picture.
                for _ in 0..600 {
                    std::thread::sleep(Duration::from_millis(100));
                    if unsafe { IsWindowVisible(self.hwnd()) } != 0 {
                        break;
                    }
                }
                if !self.visible() {
                    self.hide();
                }
            });
        }

        /// Keeps it out of screenshots, recordings and screen sharing. False if Windows wouldn't.
        pub fn hide_from_capture(self, on: bool) -> bool {
            unsafe { SetWindowDisplayAffinity(self.hwnd(), if on { WDA_EXCLUDEFROMCAPTURE } else { WDA_NONE }) != 0 }
        }

        /// Puts a file window in front of this one, which waits for the answer.
        pub fn over(self, dialog: rfd::FileDialog) -> rfd::FileDialog {
            dialog.set_parent(&self)
        }

        /// The file window that's waiting for an answer.
        fn dialog(self) -> Option<HWND> {
            unsafe { (self.0 != 0 && IsWindowEnabled(self.hwnd()) == 0).then(|| GetLastActivePopup(self.hwnd())) }
        }

        /// While cloaked the window draws but isn't seen, so an old picture never flashes up.
        fn cloak(self, on: bool) {
            let on = i32::from(on);
            unsafe { DwmSetWindowAttribute(self.hwnd(), DWMWA_CLOAK as u32, (&raw const on).cast(), 4) };
        }

        fn uncloak_in(self, milliseconds: isize) {
            if !later(UNCLOAK, milliseconds) {
                self.cloak(false);
            }
        }

        /// Ordinary windows are in the taskbar and Alt+Tab; tool windows, like the popup, stay out of both.
        fn ordinary(self, on: bool) {
            unsafe {
                let now = GetWindowLongPtrW(self.hwnd(), GWL_EXSTYLE);
                let (add, drop) = if on { (WS_EX_APPWINDOW, WS_EX_TOOLWINDOW) } else { (WS_EX_TOOLWINDOW, WS_EX_APPWINDOW) };
                let wanted = (now | add as isize) & !(drop as isize);
                if wanted != now {
                    SetWindowLongPtrW(self.hwnd(), GWL_EXSTYLE, wanted);
                }
            }
        }

        /// Asked for the way the taskbar does it, so that winit hears of it too.
        fn unminimise(self) {
            unsafe {
                if IsIconic(self.hwnd()) != 0 {
                    SendMessageW(self.hwnd(), WM_SYSCOMMAND, SC_RESTORE as usize, 0);
                }
            }
        }

        /// To the front, with the focus. Windows may refuse that to a program that wasn't itself clicked just now;
        /// an empty mouse event counts as being used, and moves nothing.
        fn front(self) {
            unsafe {
                if SetForegroundWindow(self.hwnd()) == 0 {
                    let nothing: INPUT = std::mem::zeroed();
                    SendInput(1, &nothing, size_of::<INPUT>() as i32);
                    SetForegroundWindow(self.hwnd());
                }
            }
        }

        /// Turns the popup into an ordinary window in the middle of the screen, for the settings.
        pub fn spread(self) {
            unsafe {
                SPREAD.store(true, Relaxed);
                CENTRED.store(false, Relaxed);
                self.cloak(true);
                // The taskbar only looks at what kind of window it is when it appears.
                ShowWindow(self.hwnd(), SW_HIDE);
                self.ordinary(true);
                SetWindowPos(self.hwnd(), HWND_NOTOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_FRAMECHANGED);
                ShowWindow(self.hwnd(), SW_SHOW);
                self.front();
                self.uncloak_in(120);
            }
        }

        /// Gives the settings their size, at first in the middle of the screen the popup is on. After that they stay
        /// where they were dragged, also when that is a screen with another scale.
        pub fn centre(self, size: (i32, i32)) {
            unsafe {
                let moved = CENTRED.swap(true, Relaxed);
                let work = Screen::of(MonitorFromWindow(self.hwnd(), MONITOR_DEFAULTTONEAREST)).work;
                let (w, h) = (size.0.min(work.right - work.left), size.1.min(work.bottom - work.top));
                let (x, y) = ((work.left + work.right - w) / 2, (work.top + work.bottom - h) / 2);
                SetWindowPos(self.hwnd(), ptr::null_mut(), x, y, w, h, SWP_NOACTIVATE | SWP_NOZORDER | if moved { SWP_NOMOVE } else { 0 });
            }
        }

        pub fn show(self) {
            unsafe {
                if SPREAD.load(Relaxed) {
                    self.unminimise();
                    ShowWindow(self.hwnd(), SW_SHOW);
                    self.front();
                    return;
                }
                self.cloak(true);
                self.unminimise();
                self.ordinary(false);
                ShowWindow(self.hwnd(), SW_SHOW);
                self.place(None);
                self.front();
                self.uncloak_in(90);
            }
        }

        /// Sizes the popup and keeps it against its icon. `None` keeps the current size.
        pub fn place(self, size: Option<(i32, i32)>) {
            unsafe {
                // Winit has its own idea of what kind of window this is, and gets its way when it first shows it.
                self.ordinary(false);
                let mut now: RECT = std::mem::zeroed();
                GetWindowRect(self.hwnd(), &mut now);
                let (w, h) = size.unwrap_or((now.right - now.left, now.bottom - now.top));
                let (x, edge) = anchor().unwrap_or_else(|| {
                    let Screen { work, gap, .. } = Screen::at(0, 0);
                    ((work.left + work.right - w) / 2, work.bottom - gap)
                });
                let Screen { work, whole, gap } = Screen::at(x, edge);
                let x = x.min(work.right - w - gap).max(work.left + gap);
                // In the top half it hangs down from a bar along the top, otherwise it stands on the bar.
                let y = if edge < (whole.top + whole.bottom) / 2 { edge } else { edge - h };
                // The screen may have changed since: whatever happens, all of it has to be in view.
                let y = y.min(work.bottom - h).max(work.top);
                if size.is_none() || (now.left, now.top, now.right - now.left, now.bottom - now.top) != (x, y, w, h) {
                    SetWindowPos(self.hwnd(), HWND_TOPMOST, x, y, w, h, SWP_NOACTIVATE);
                }
            }
        }
    }

    pub fn anchor() -> Option<(i32, i32)> {
        *ANCHOR.lock().unwrap()
    }

    pub fn set_anchor(at: Option<(i32, i32)>) {
        *ANCHOR.lock().unwrap() = at;
    }

    // ------------------------------------------------------------ the icon

    /// The icon was clicked: open above it (or below, for a bar along the top).
    fn clicked(shell: &Shell) {
        let window = shell.window;
        unsafe {
            // The click already took the focus, which closed the popup: that was the whole point of it.
            let just_closed = GetTickCount64().saturating_sub(HIDDEN_AT.load(Relaxed)) < 300;
            if window.dialog().is_none() && ((window.visible() && !SPREAD.load(Relaxed)) || just_closed) {
                window.hide();
                return;
            }
            let mut at = POINT { x: 0, y: 0 };
            GetCursorPos(&mut at);
            let Screen { work, whole, gap } = Screen::at(at.x, at.y);
            let half_bar = gap * 3;
            let down = at.y < (whole.top + whole.bottom) / 2;
            let edge = if down { work.top.max(at.y + half_bar) } else { work.bottom.min(at.y - half_bar) };
            // Not past the side: that would be the next screen.
            set_anchor(Some(((at.x - half_bar).max(whole.left), edge)));
        }
        open(shell);
    }

    fn open(shell: &Shell) {
        let window = shell.window;
        if let Some(dialog) = window.dialog() {
            unsafe { SetForegroundWindow(dialog) };
            return;
        }
        if SPREAD.swap(false, Relaxed) {
            window.cloak(true);
            window.unminimise();
            unsafe { ShowWindow(window.hwnd(), SW_HIDE) };
        }
        (shell.tell)(Event::Opened);
        window.show();
        (shell.tell)(Event::Tick);
    }

    fn locked(shell: &Shell) {
        (shell.tell)(Event::Locked);
        // The app hears nothing while a file window is open.
        if let Some(dialog) = shell.window.dialog() {
            unsafe { PostMessageW(dialog, WM_CLOSE, 0, 0) };
        }
        forget_copied();
        shell.window.hide();
    }

    /// False if the app is already running, in which case its popup has been opened, unless this was a quiet start.
    pub fn first_instance(quietly: bool) -> bool {
        unsafe {
            // Held for the life of the process on purpose.
            let ours = CreateMutexW(ptr::null(), 0, wide(&format!("Local\\{NAME}.single-instance")).as_ptr());
            let why = GetLastError();
            // Refused: it exists, and belongs to a copy that was started as administrator.
            if why != ERROR_ALREADY_EXISTS && !(ours.is_null() && why == ERROR_ACCESS_DENIED) {
                return true;
            }
            // The other one may only just have been started.
            for _ in 0..if quietly { 0 } else { 50 } {
                let other = FindWindowW(tray_class().as_ptr(), ptr::null());
                if !other.is_null() {
                    let mut process = 0;
                    GetWindowThreadProcessId(other, &mut process);
                    AllowSetForegroundWindow(process);
                    PostMessageW(other, OPEN, 0, 0);
                    break;
                }
                std::thread::sleep(Duration::from_millis(100));
            }
            false
        }
    }

    fn tray_icon(hwnd: HWND, message: NOTIFY_ICON_MESSAGE) -> bool {
        unsafe {
            let mut icon: NOTIFYICONDATAW = std::mem::zeroed();
            icon.cbSize = size_of::<NOTIFYICONDATAW>() as u32;
            icon.hWnd = hwnd;
            icon.uID = 1;
            icon.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
            icon.uCallbackMessage = TRAY;
            let size = GetSystemMetrics(SM_CXSMICON) * 2;
            icon.hIcon = LoadImageW(GetModuleHandleW(ptr::null()), 2 as *const u16, IMAGE_ICON, size, size, LR_SHARED);
            for (to, from) in icon.szTip.iter_mut().zip(wide(NAME)) {
                *to = from;
            }
            Shell_NotifyIconW(message, &icon) != 0
        }
    }

    /// Asks Windows for the icon, the shortcut and word of being locked. Any of them may be refused while Windows is
    /// still starting, or while another program has the shortcut, so what's missing is asked for again on every tick.
    fn settle(hwnd: HWND) {
        let ask = |has: &AtomicBool, get: &dyn Fn() -> bool| {
            if !has.load(Relaxed) {
                has.store(get(), Relaxed);
            }
        };
        // A busy bar can say no and still add it. Then changing it works.
        ask(&HAS_ICON, &|| tray_icon(hwnd, NIM_ADD) || tray_icon(hwnd, NIM_MODIFY));
        ask(&HEARS_LOCK, &|| unsafe { WTSRegisterSessionNotification(hwnd, NOTIFY_FOR_THIS_SESSION) != 0 });
        ask(&HAS_SHORTCUT, &|| claim(hwnd, SHORTCUT_WANTED.load(Relaxed)));
    }

    /// Asks Windows for one of the shortcuts. Each has a number of its own, so a new one can be had before the old one goes.
    fn claim(hwnd: HWND, at: usize) -> bool {
        let (with, key) = match Shortcut::ALL[at] {
            Shortcut::CtrlAlt2 => (MOD_CONTROL | MOD_ALT, u32::from(b'2')),
            Shortcut::CtrlAltS => (MOD_CONTROL | MOD_ALT, u32::from(b'S')),
            Shortcut::CtrlAltSpace => (MOD_CONTROL | MOD_ALT, u32::from(VK_SPACE)),
            Shortcut::CtrlShiftSpace => (MOD_CONTROL | MOD_SHIFT, u32::from(VK_SPACE)),
            // The key above Tab, whatever this keyboard calls it.
            Shortcut::AltBacktick => match unsafe { MapVirtualKeyW(0x29, MAPVK_VSC_TO_VK) } {
                0 => (MOD_ALT, u32::from(VK_OEM_3)),
                key => (MOD_ALT, key),
            },
            Shortcut::Off => return true,
        };
        unsafe { RegisterHotKey(hwnd, at as i32 + 1, with | MOD_NOREPEAT, key) != 0 }
    }

    /// Goes over to another shortcut. If another program has that one, the old one stays.
    fn change_shortcut(hwnd: HWND, to: usize) -> bool {
        let now = SHORTCUT_WANTED.load(Relaxed);
        if to == now && HAS_SHORTCUT.load(Relaxed) {
            return true;
        }
        if !claim(hwnd, to) {
            return false;
        }
        if to != now && HAS_SHORTCUT.load(Relaxed) && Shortcut::ALL[now] != Shortcut::Off {
            unsafe { UnregisterHotKey(hwnd, now as i32 + 1) };
        }
        SHORTCUT_WANTED.store(to, Relaxed);
        HAS_SHORTCUT.store(true, Relaxed);
        true
    }

    /// False if another program has it, in which case the one from before still works. Before the icon is there it's only
    /// remembered, to be asked for along with it.
    pub fn set_shortcut(to: Shortcut) -> bool {
        let at = Shortcut::ALL.iter().position(|s| *s == to).unwrap_or(0);
        if tray_window().is_null() {
            SHORTCUT_WANTED.store(at, Relaxed);
            return true;
        }
        // Only the thread that owns the icon's window can, and this waits for it.
        unsafe { SendMessageW(tray_window(), SHORTCUT, at, 0) != 0 }
    }

    /// Nothing will be due for this long, so ticks can wait. Every one of them wakes the whole window up.
    pub fn rest(time: Duration) {
        NEXT_TICK.store(unsafe { GetTickCount64() } + time.as_millis() as u64, Relaxed);
    }

    /// Plays a whole WAV file while everything else goes on. Another one cuts it short.
    pub fn play(file: &'static [u8]) {
        use windows_sys::Win32::Media::Audio::{PlaySoundW, SND_ASYNC, SND_MEMORY, SND_NODEFAULT};
        unsafe { PlaySoundW(file.as_ptr().cast(), ptr::null_mut(), SND_MEMORY | SND_ASYNC | SND_NODEFAULT) };
    }

    /// Windows has a switch for animations, under Accessibility.
    pub fn wants_calm() -> bool {
        let mut on = 1i32;
        let asked = unsafe { SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, (&raw mut on).cast(), 0) };
        asked != 0 && on == 0
    }

    /// False while another program owns the shortcut.
    pub fn shortcut_works() -> bool {
        HAS_SHORTCUT.load(Relaxed)
    }

    unsafe extern "system" fn tray_proc(hwnd: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT {
        let Some(shell) = SHELL.get() else { return unsafe { DefWindowProcW(hwnd, message, w, l) } };
        match message {
            TRAY => {
                if matches!(l as u32, WM_LBUTTONUP | WM_RBUTTONUP) {
                    clicked(shell);
                }
            }
            OPEN => open(shell),
            WM_HOTKEY => {
                // Something else may have the focus while it waits, for a picture to be dropped on it for example.
                let in_use = shell.window.visible() && unsafe { GetForegroundWindow() } == shell.window.hwnd();
                if in_use && !SPREAD.load(Relaxed) {
                    shell.window.hide();
                } else if shell.window.visible() && !SPREAD.load(Relaxed) && shell.window.dialog().is_none() {
                    // It's there already, waiting with a code for example.
                    shell.window.front();
                } else {
                    open(shell);
                }
            }
            LATER => unsafe {
                SetTimer(hwnd, w, l as u32, None);
            },
            WM_TIMER if w == UNCLOAK => {
                unsafe { KillTimer(hwnd, UNCLOAK) };
                shell.window.cloak(false);
                // Becoming an ordinary window means going away for a moment, and the focus may have gone elsewhere.
                if SPREAD.load(Relaxed) && shell.window.visible() && unsafe { GetForegroundWindow() } != shell.window.hwnd() {
                    shell.window.front();
                }
            }
            WM_TIMER if w == WIPE => {
                // Not due yet, or busy: the timer comes round again.
                let due = COPIED.lock().unwrap().as_ref().is_none_or(|(_, at)| *at <= unsafe { GetTickCount64() });
                if due && forget_copied() {
                    unsafe { KillTimer(hwnd, WIPE) };
                }
            }
            WM_TIMER => {
                settle(hwnd);
                if unsafe { GetTickCount64() } >= NEXT_TICK.load(Relaxed) {
                    (shell.tell)(Event::Tick);
                }
            }
            WM_WTSSESSION_CHANGE if matches!(w as u32, WTS_SESSION_LOCK | WTS_CONSOLE_DISCONNECT | WTS_REMOTE_DISCONNECT) => locked(shell),
            WM_POWERBROADCAST => {
                if w as u32 == PBT_APMSUSPEND {
                    locked(shell);
                }
                return 1;
            }
            SHORTCUT => return LRESULT::from(w < Shortcut::ALL.len() && change_shortcut(hwnd, w)),
            GONE => {
                HAS_ICON.store(tray_icon(hwnd, NIM_DELETE), Relaxed);
            }
            // Only the app itself decides when the icon goes.
            WM_CLOSE => {}
            // The bar was restarted or replaced, and has forgotten every icon.
            _ if message == shell.taskbar_created => {
                HAS_ICON.store(false, Relaxed);
                settle(hwnd);
            }
            _ => return unsafe { DefWindowProcW(hwnd, message, w, l) },
        }
        0
    }

    /// Puts the icon on the bar and listens for it, for the shortcut, and for Windows locking or going to sleep.
    /// Says whether the shortcut works, which can still change: see `shortcut_works`.
    pub fn start_shell(window: Window, tell: impl Fn(Event) + Send + Sync + 'static) -> bool {
        let (send, receive) = std::sync::mpsc::channel();
        std::thread::spawn(move || unsafe {
            let class = tray_class();
            let module = GetModuleHandleW(ptr::null());
            let taskbar_created = RegisterWindowMessageW(wide("TaskbarCreated").as_ptr());
            let _ = SHELL.set(Shell { window, tell: Box::new(tell), taskbar_created });
            let mut kind: WNDCLASSW = std::mem::zeroed();
            kind.lpfnWndProc = Some(tray_proc);
            kind.hInstance = module;
            kind.lpszClassName = class.as_ptr();
            RegisterClassW(&kind);
            // Never shown, but a real top-level window: only those hear that the bar was restarted.
            let hwnd = CreateWindowExW(WS_EX_TOOLWINDOW, class.as_ptr(), ptr::null(), WS_POPUP, 0, 0, 0, 0, ptr::null_mut(), ptr::null_mut(), module, ptr::null());
            // When run as administrator, these would otherwise not get through from ordinary programs.
            for message in [taskbar_created, TRAY, OPEN] {
                ChangeWindowMessageFilterEx(hwnd, message, MSGFLT_ALLOW, ptr::null_mut());
            }
            TRAY_WINDOW.store(hwnd as isize, Relaxed);
            settle(hwnd);
            // Not to the millisecond, so Windows can let it go along with something else that wakes the PC up.
            SetCoalescableTimer(hwnd, TICK, 5000, None, 1000);
            let _ = send.send(());
            let mut message: MSG = std::mem::zeroed();
            while GetMessageW(&mut message, ptr::null_mut(), 0, 0) > 0 {
                DispatchMessageW(&message);
            }
        });
        let _ = receive.recv();
        shortcut_works()
    }

    pub fn remove_icon() {
        if !tray_window().is_null() {
            unsafe { SendMessageW(tray_window(), GONE, 0, 0) };
        }
    }

    // ------------------------------------------------------------ everything else

    /// Opens a folder in File Explorer.
    pub fn show_folder(folder: &Path) {
        let folder = wide(&folder.to_string_lossy());
        unsafe { ShellExecuteW(ptr::null_mut(), wide("explore").as_ptr(), folder.as_ptr(), ptr::null(), ptr::null(), SW_SHOWNORMAL) };
    }

    /// Opens a web page in whatever browser this person uses. Only what `stash::site::page` made may come here, and it's
    /// checked once more: ShellExecute would start a program just as happily.
    pub fn open_page(page: &str) -> Result<(), String> {
        if stash::site::page(page).as_deref() != Some(page) {
            return Err("That isn't a web address that can be opened.".into());
        }
        let page = wide(page);
        let result = unsafe { ShellExecuteW(ptr::null_mut(), wide("open").as_ptr(), page.as_ptr(), ptr::null(), ptr::null(), SW_SHOWNORMAL) };
        // Anything up to 32 is an error.
        if result as usize > 32 { Ok(()) } else { Err("Windows couldn't open your browser.".into()) }
    }

    /// Mixed in, so that a program that simply tries everything it finds on Windows gets nothing. Never change it.
    const PURPOSE: &[u8] = b"codes key for this pc";

    /// How far the clock on the wall was, is or will be ahead of the one in London without summer time, in seconds.
    pub fn ahead_of_utc(unix_seconds: u64) -> i64 {
        // Tenths of a microsecond since 1601.
        const EPOCH: u64 = 11_644_473_600;
        let ticks = (unix_seconds + EPOCH) * 10_000_000;
        let there = FILETIME { dwLowDateTime: ticks as u32, dwHighDateTime: (ticks >> 32) as u32 };
        unsafe {
            let (mut utc, mut local, mut here) = (std::mem::zeroed(), std::mem::zeroed(), there);
            if FileTimeToSystemTime(&there, &mut utc) == 0 || SystemTimeToTzSpecificLocalTime(ptr::null(), &utc, &mut local) == 0 || SystemTimeToFileTime(&local, &mut here) == 0 {
                return 0;
            }
            let here = (u64::from(here.dwHighDateTime) << 32 | u64::from(here.dwLowDateTime)) / 10_000_000;
            here as i64 - (unix_seconds + EPOCH) as i64
        }
    }

    /// Encrypts with a key tied to this person's Windows sign-in.
    pub fn protect(secret: &[u8]) -> Option<Zeroizing<Vec<u8>>> {
        dpapi(secret, PURPOSE, true)
    }

    pub fn unprotect(sealed: &[u8]) -> Option<Zeroizing<Vec<u8>>> {
        // Early versions had no purpose.
        dpapi(sealed, PURPOSE, false).or_else(|| dpapi(sealed, &[], false))
    }

    fn dpapi(input: &[u8], purpose: &[u8], seal: bool) -> Option<Zeroizing<Vec<u8>>> {
        unsafe {
            let blob = |bytes: &[u8]| CRYPT_INTEGER_BLOB { cbData: bytes.len() as u32, pbData: bytes.as_ptr().cast_mut() };
            let (source, purpose, mut result) = (blob(input), blob(purpose), CRYPT_INTEGER_BLOB { cbData: 0, pbData: ptr::null_mut() });
            let ok = if seal {
                CryptProtectData(&source, ptr::null(), &purpose, ptr::null(), ptr::null(), CRYPTPROTECT_UI_FORBIDDEN, &mut result)
            } else {
                CryptUnprotectData(&source, ptr::null_mut(), &purpose, ptr::null(), ptr::null(), CRYPTPROTECT_UI_FORBIDDEN, &mut result)
            };
            if ok == 0 || result.pbData.is_null() {
                return None;
            }
            let bytes = std::slice::from_raw_parts_mut(result.pbData, result.cbData as usize);
            let copy = Zeroizing::new(bytes.to_vec());
            zeroize::Zeroize::zeroize(bytes);
            LocalFree(result.pbData.cast());
            Some(copy)
        }
    }

    /// Every monitor, as one picture held only in memory.
    pub fn capture_screen() -> Result<GrayImage, String> {
        unsafe {
            let (x, y) = (GetSystemMetrics(SM_XVIRTUALSCREEN), GetSystemMetrics(SM_YVIRTUALSCREEN));
            let (w, h) = (GetSystemMetrics(SM_CXVIRTUALSCREEN), GetSystemMetrics(SM_CYVIRTUALSCREEN));
            if w <= 0 || h <= 0 {
                return Err("Windows reported no screen.".into());
            }
            let screen = GetDC(ptr::null_mut());
            let memory = CreateCompatibleDC(screen);
            let bitmap = CreateCompatibleBitmap(screen, w, h);
            let before = SelectObject(memory, bitmap);
            let copied = BitBlt(memory, 0, 0, w, h, screen, x, y, SRCCOPY) != 0;
            SelectObject(memory, before);

            let mut info: BITMAPINFO = std::mem::zeroed();
            info.bmiHeader = BITMAPINFOHEADER {
                biSize: size_of::<BITMAPINFOHEADER>() as u32,
                biWidth: w,
                biHeight: -h, // top row first
                biPlanes: 1,
                biBitCount: 32,
                biCompression: BI_RGB,
                ..std::mem::zeroed()
            };
            let mut pixels = vec![0u8; w as usize * h as usize * 4];
            let rows = GetDIBits(memory, bitmap, 0, h as u32, pixels.as_mut_ptr().cast(), &mut info, DIB_RGB_COLORS);
            DeleteObject(bitmap);
            DeleteDC(memory);
            ReleaseDC(ptr::null_mut(), screen);
            if !copied || rows != h {
                return Err("Windows didn't allow a look at the screen.".into());
            }
            let gray = pixels
                .chunks_exact(4)
                .map(|p| ((u32::from(p[0]) * 29 + u32::from(p[1]) * 150 + u32::from(p[2]) * 77) >> 8) as u8)
                .collect();
            GrayImage::from_raw(w as u32, h as u32, gray).ok_or_else(|| "The screen picture was incomplete.".into())
        }
    }

    const RUN: &str = "Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    /// Where Task Manager keeps what was switched off there. An odd first byte means off.
    const APPROVED: &str = "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\Run";
    /// Tells our entries from other people's.
    const QUIETLY: &str = " --minimized";

    /// What Windows starts under this name.
    fn run_entry(name: &str) -> Option<String> {
        let (mut text, mut size) = ([0u16; 2048], 4096);
        let (key, name) = (wide(RUN), wide(name));
        let result =
            unsafe { RegGetValueW(HKEY_CURRENT_USER, key.as_ptr(), name.as_ptr(), RRF_RT_REG_SZ, ptr::null_mut(), text.as_mut_ptr().cast(), &mut size) };
        (result == 0).then(|| String::from_utf16_lossy(&text[..(size as usize / 2).saturating_sub(1)]))
    }

    fn switched_off(name: &str) -> bool {
        let (mut state, mut size) = ([0u8; 64], 64);
        let (key, name) = (wide(APPROVED), wide(name));
        let result =
            unsafe { RegGetValueW(HKEY_CURRENT_USER, key.as_ptr(), name.as_ptr(), RRF_RT_REG_BINARY, ptr::null_mut(), state.as_mut_ptr().cast(), &mut size) };
        result == 0 && state[0] & 1 == 1
    }

    fn run_command() -> Result<String, String> {
        let exe = std::env::current_exe().map_err(|e| e.to_string())?;
        Ok(format!("\"{}\"{QUIETLY}", exe.display()))
    }

    fn write_run_entry() -> Result<(), String> {
        let command = wide(&run_command()?);
        let (key, name, size) = (wide(RUN), wide(NAME), (command.len() * 2) as u32);
        let result = unsafe { RegSetKeyValueW(HKEY_CURRENT_USER, key.as_ptr(), name.as_ptr(), REG_SZ, command.as_ptr().cast(), size) };
        if result == 0 { Ok(()) } else { Err(format!("Windows refused the change (error {result}).")) }
    }

    fn remove_value(key: &str, name: &str) -> u32 {
        unsafe { RegDeleteKeyValueW(HKEY_CURRENT_USER, wide(key).as_ptr(), wide(name).as_ptr()) }
    }

    /// True only if Windows really will start this copy of the program.
    pub fn starts_with_windows() -> bool {
        let ours = run_command().unwrap_or_default();
        run_entry(NAME).is_some_and(|entry| entry.eq_ignore_ascii_case(&ours)) && !switched_off(NAME)
    }

    pub fn set_starts_with_windows(on: bool) -> Result<(), String> {
        if on {
            write_run_entry()?;
            remove_value(APPROVED, NAME);
            return Ok(());
        }
        match remove_value(RUN, NAME) {
            0 | 2 => Ok(()), // gone, or never there
            result => Err(format!("Windows refused the change (error {result}).")),
        }
    }

    /// The program was moved: Windows is told where it is now, unless the entry is for another copy that's still there.
    pub fn follow_move() {
        let moved = run_entry(NAME).is_some_and(|entry| entry.trim_start_matches('"').split('"').next().is_some_and(|exe| !Path::new(exe).exists()));
        if moved {
            let _ = write_run_entry();
        }
    }

    /// Stops Windows from starting the app under a name it used to have. True if it did until now.
    pub fn forget_old_name(name: &str) -> bool {
        if name == NAME || !run_entry(name).is_some_and(|entry| entry.ends_with(QUIETLY)) {
            return false;
        }
        let was_on = !switched_off(name);
        remove_value(APPROVED, name);
        remove_value(RUN, name) == 0 && was_on
    }
}

#[cfg(not(windows))]
pub use elsewhere::*;

/// Enough to work on the app and to test it.
#[cfg(not(windows))]
mod elsewhere {
    use super::Shortcut;
    use std::{
        cell::Cell,
        path::Path,
        sync::Mutex,
        time::{Duration, Instant},
    };
    use zeroize::Zeroizing;

    pub const CAN_SCAN: bool = false;
    pub const CAN_REMEMBER: bool = false;

    #[derive(Clone, Copy, PartialEq)]
    #[allow(dead_code)]
    pub enum Event {
        Opened,
        Locked,
        Tick,
    }
    #[derive(Clone, Copy)]
    pub struct Window;
    impl Window {
        pub fn of(_: &eframe::CreationContext<'_>) -> Self {
            Self
        }
        pub fn visible(self) -> bool {
            true
        }
        pub fn hide(self) {}
        pub fn hide_once_drawn(self) {}
        pub fn hide_from_capture(self, _: bool) -> bool {
            false
        }
        pub fn over(self, dialog: rfd::FileDialog) -> rfd::FileDialog {
            dialog
        }
        pub fn show(self) {}
        pub fn spread(self) {}
        pub fn centre(self, _: (i32, i32)) {}
        pub fn place(self, _: Option<(i32, i32)>) {}
    }
    pub fn harden() {}
    pub fn alert(text: &str) {
        eprintln!("{text}");
    }
    pub fn anchor() -> Option<(i32, i32)> {
        None
    }
    pub fn set_anchor(_: Option<(i32, i32)>) {}
    pub fn first_instance(_: bool) -> bool {
        true
    }
    pub fn start_shell(_: Window, _: impl Fn(Event) + Send + Sync + 'static) -> bool {
        false
    }
    pub fn rest(_: Duration) {}
    pub fn play(_: &'static [u8]) {}
    pub fn wants_calm() -> bool {
        false
    }
    thread_local! {
        /// As if another program had this one.
        pub static TAKEN: Cell<Option<Shortcut>> = const { Cell::new(None) };
    }
    pub fn shortcut_works() -> bool {
        true
    }
    pub fn set_shortcut(to: Shortcut) -> bool {
        TAKEN.get() != Some(to)
    }
    pub fn remove_icon() {}
    pub fn show_folder(folder: &Path) {
        let _ = std::process::Command::new("xdg-open").arg(folder).spawn();
    }

    /// Nothing is opened here: there may be no browser, and tests shouldn't start one.
    pub fn open_page(page: &str) -> Result<(), String> {
        if stash::site::page(page).as_deref() == Some(page) { Ok(()) } else { Err("That isn't a web address that can be opened.".into()) }
    }

    /// The last secret copied, and which copy that was.
    static COPIED: Mutex<Option<(Zeroizing<String>, Instant)>> = Mutex::new(None);

    /// Of no use to anyone but whoever works on this, so it's not worth finding out.
    pub fn ahead_of_utc(_: u64) -> i64 {
        0
    }

    pub fn copy_secret(secret: &str, seconds: u64) -> Result<(), String> {
        if cfg!(test) {
            return Ok(());
        }
        let mut clipboard = arboard::Clipboard::new().map_err(|e| e.to_string())?;
        clipboard.set_text(secret).map_err(|e| e.to_string())?;
        let when = Instant::now();
        *COPIED.lock().unwrap() = Some((Zeroizing::new(secret.to_owned()), when));
        std::thread::spawn(move || {
            // Here the clipboard lives only as long as this handle.
            let _clipboard = clipboard;
            std::thread::sleep(Duration::from_secs(seconds));
            let latest = COPIED.lock().unwrap().as_ref().is_some_and(|(_, at)| *at == when);
            if latest {
                forget_copied();
            }
        });
        Ok(())
    }
    pub fn forget_copied() -> bool {
        let copied = COPIED.lock().unwrap().take();
        if let Some((secret, _)) = copied
            && let Ok(mut clipboard) = arboard::Clipboard::new()
            && clipboard.get_text().is_ok_and(|text| text == *secret)
        {
            let _ = clipboard.clear();
        }
        true
    }
    /// The tests stand in for Windows here, without protecting anything.
    pub fn protect(secret: &[u8]) -> Option<Zeroizing<Vec<u8>>> {
        cfg!(test).then(|| Zeroizing::new(secret.to_vec()))
    }
    pub fn unprotect(sealed: &[u8]) -> Option<Zeroizing<Vec<u8>>> {
        cfg!(test).then(|| Zeroizing::new(sealed.to_vec()))
    }
    pub fn capture_screen() -> Result<image::GrayImage, String> {
        Err("Screen scanning works on Windows only.".into())
    }
    pub fn starts_with_windows() -> bool {
        false
    }
    pub fn set_starts_with_windows(_: bool) -> Result<(), String> {
        Err("This works on Windows only.".into())
    }
    pub fn follow_move() {}
    pub fn forget_old_name(_: &str) -> bool {
        false
    }
}
