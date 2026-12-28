#![windows_subsystem = "windows"]

mod find;
mod app;
mod platform;
#[cfg(windows)]
// Not everything in it is for an app with an icon file.
#[allow(dead_code)]
mod taskbar;
#[cfg(windows)]
#[cfg_attr(test, allow(dead_code))]
mod watch;
mod wiping;

use eframe::egui;
use stash::NAME;

#[global_allocator]
static MEMORY: wiping::Wiping = wiping::Wiping(std::alloc::System);

fn main() -> eframe::Result {
    platform::harden();
    if std::env::args().any(|arg| arg == "--quit") {
        std::process::exit(i32::from(!platform::quit_running()));
    }
    let quietly = std::env::args().any(|arg| arg == "--minimized");
    if !platform::first_instance(quietly) {
        return Ok(());
    }
    platform::follow_move();
    let icon = eframe::icon_data::from_png_bytes(include_bytes!("../assets/icon.png")).unwrap_or_default();
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_title(NAME)
            .with_app_id(NAME.to_lowercase())
            .with_icon(icon)
            .with_decorations(false)
            .with_resizable(false)
            .with_taskbar(false)
            .with_always_on_top()
            // Starting with Windows shouldn't take the focus from anything.
            .with_active(!quietly)
            // Off to the side until it knows where it belongs.
            .with_position([-10_000.0, -10_000.0])
            .with_inner_size([app::WIDTH, 60.0]),
        ..Default::default()
    };
    let result = eframe::run_native(NAME, options, Box::new(move |cc| Ok(Box::new(app::App::new(cc, quietly)))));
    platform::forget_at_last();
    platform::remove_icon();
    if let Err(why) = &result {
        platform::alert(&format!("{NAME} couldn't open its window. Updating or reinstalling the graphics driver usually fixes this. Your passwords are safe.\n\n{why}"));
    }
    result
}
