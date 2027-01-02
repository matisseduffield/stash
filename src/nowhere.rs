//! Stands in for `run` where there's no Windows: on Linux eframe brings the window itself.

use eframe::egui;

#[cfg(target_os = "linux")]
pub fn window_of(look: egui::ViewportBuilder, make: impl FnOnce(&eframe::CreationContext<'_>) -> Box<dyn eframe::App> + 'static) -> Result<(), String> {
    // For the settings, which are in the bar like any other window.
    let look = match eframe::icon_data::from_png_bytes(include_bytes!("../assets/icon.png")) {
        Ok(icon) => look.with_icon(icon),
        Err(_) => look,
    };
    use winit::platform::x11::EventLoopBuilderExtX11;
    let options = eframe::NativeOptions { viewport: look.with_transparent(true), renderer: eframe::Renderer::Glow, event_loop_builder: Some(Box::new(|builder| _ = builder.with_x11())), ..Default::default() };
    eframe::run_native(stash::NAME, options, Box::new(move |cc| Ok(make(cc)))).map_err(|why| why.to_string())
}

#[cfg(not(target_os = "linux"))]
pub fn window_of(_: egui::ViewportBuilder, _: impl FnOnce(&eframe::CreationContext<'_>) -> Box<dyn eframe::App> + 'static) -> Result<(), String> {
    Err("Only on Windows and Linux".into())
}

#[allow(dead_code)]
pub fn soon() {}
