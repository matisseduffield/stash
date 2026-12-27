//! A piece of the popup inside the settings, drawn by the same code, so that it shows what an option does right away.

use super::{popup::{Face, Inside, Pose, draw_row, due}, settings::{SHADOW, white}, *};
use std::sync::OnceLock;

/// Two made-up logins, the first of them the one used most, and the code that goes with the other.
struct Sample {
    rows: Vec<Row>,
    code: Account,
}

fn sample() -> Option<&'static Sample> {
    static SAMPLE: OnceLock<Option<Sample>> = OnceLock::new();
    let make = || {
        let login = |name: &str| Login { id: name.into(), title: name.into(), username: "sam@gmail.com".into(), ..Default::default() };
        let code = Account::from_key("GitHub", "sam@gmail.com", "GEZDGNBVGY3TQOJQ").ok()?;
        let rows = rows::build(&[login("Spotify"), login("GitHub")], std::slice::from_ref(&code), &Default::default(), &[("Spotify".to_owned(), 1)].into());
        Some(Sample { rows, code })
    };
    SAMPLE.get_or_init(make).as_ref()
}

impl App {
    pub fn preview(&mut self, ui: &mut egui::Ui) {
        let Some(sample) = sample() else { return };
        let mut order: Vec<&Row> = sample.rows.iter().collect();
        if self.settings.order == Order::Name {
            order.sort_by_key(|row| &row.name);
        }
        let tall = order.len() as f32 * ROW + 2.0 * MARGIN;
        let (desk, _) = ui.allocate_exact_size(vec2(ui.available_width(), tall + 32.0), Sense::hover());
        backdrop(ui.painter(), desk);
        let panel = Rect::from_center_size(desk.center(), vec2(WIDTH, tall));
        let panel = panel.translate(vec2(motion::near(ui.ctx(), panel.min.x) - panel.min.x, 0.0));
        ui.painter().add(SHADOW.as_shape(panel, CornerRadius::same(10)));
        ui.painter().rect(panel, CornerRadius::same(10), look().panel, Stroke::new(1.0, white(26.0)), egui::StrokeKind::Outside);

        let start = panel.min + Vec2::splat(MARGIN);
        let size = vec2(WIDTH - 2.0 * MARGIN, ROW);
        let spot = |place: f32| Rect::from_min_size(start + vec2(0.0, motion::near(ui.ctx(), place * ROW)), size);
        // It answers to the pointer as the popup would, except that there's nothing to copy.
        let pointed = (0..order.len()).find(|at| ui.rect_contains_pointer(spot(*at as f32)));
        let lit = motion::follow(ui.ctx(), egui::Id::unique("lit sample"), pointed.unwrap_or(0) as f32, 0.10);
        ui.painter().rect_filled(spot(lit), CornerRadius::same(10), look().raised);
        for (at, row) in order.into_iter().enumerate() {
            let place = motion::follow(ui.ctx(), egui::Id::unique(("sample", &row.name)), at as f32, motion::SMOOTH);
            let has_code = row.code.is_some();
            // When they change places, the one going down lets the other pass.
            let seen = if at > 0 { 1.0 - 1.6 * (place - place.round()).abs() } else { 1.0 };
            let pose = Pose { rect: spot(place), seen, selected: pointed.unwrap_or(0) == at, pointed: pointed == Some(at) };
            let inside = Inside {
                picture: row.icon.and_then(|icon| self.picture(ui.ctx(), icon)),
                below: if self.settings.few_names { "" } else { self.under(row) },
                face: Some(if has_code { Face::Code } else { Face::Hidden }),
                account: has_code.then_some(&sample.code),
                covered: self.settings.hide_codes && pointed != Some(at),
            };
            draw_row(ui, row, pose, inside);
        }
        if self.window.visible() && ui.is_rect_visible(panel) {
            ui.ctx().request_repaint_after(due(&sample.code));
        }
    }
}

/// Something like a desktop for it to stand on.
fn backdrop(painter: &egui::Painter, rect: Rect) {
    shaded(painter, rect, Color32::from_rgb(0x3A, 0x54, 0x50), Color32::from_rgb(0x1F, 0x2B, 0x32));
}

/// A card that goes from one colour in its top left corner to another.
pub fn shaded(painter: &egui::Painter, rect: Rect, light: Color32, dark: Color32) {
    let shade = |at: egui::Pos2| light.lerp_to_gamma(dark, ((at.x - rect.min.x) / rect.width() * 0.6 + (at.y - rect.min.y) / rect.height() * 0.4).clamp(0.0, 1.0));
    let mut edge = Vec::new();
    egui::epaint::tessellator::path::rounded_rectangle(&mut edge, egui::epaint::RoundedRect::new(rect, 14.0));
    let mut mesh = egui::Mesh::default();
    mesh.colored_vertex(rect.center(), shade(rect.center()));
    for (i, at) in edge.iter().enumerate() {
        mesh.colored_vertex(*at, shade(*at));
        mesh.add_triangle(0, i as u32 + 1, (i as u32 + 1) % edge.len() as u32 + 1);
    }
    painter.add(mesh);
    // A mesh has no soft edge of its own.
    painter.rect_stroke(rect, CornerRadius::same(14), Stroke::new(1.0, white(20.0)), egui::StrokeKind::Middle);
}
