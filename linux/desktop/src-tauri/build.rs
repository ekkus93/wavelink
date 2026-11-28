mod icon;

fn main() {
    // Text-only source for the icon: reproducible in clean checkouts.
    std::fs::create_dir_all("icons").expect("create icons");
    let file = std::fs::File::create("icons/icon.png").expect("icon output");
    let mut encoder = png::Encoder::new(file, 32, 32);
    encoder.set_color(png::ColorType::Rgba);
    encoder.set_depth(png::BitDepth::Eight);
    encoder.write_header().expect("PNG header").write_image_data(&icon::rgba()).expect("PNG pixels");
    tauri_build::build();
}
