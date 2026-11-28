pub fn rgba() -> Vec<u8> {
    let mut rgba = Vec::with_capacity(32 * 32 * 4);
    for y in 0..32 {
        for x in 0..32 {
            let wave = if x < 8 { 8 + x } else if x < 16 { 24 - x } else if x < 24 { x - 8 } else { 40 - x };
            let color = if x >= 3 && x <= 28 && (y as i32 - wave - 3).abs() <= 2 {
                if x < 16 { [167, 139, 250, 255] } else { [45, 212, 191, 255] }
            } else if x > 0 && x < 31 && y > 0 && y < 31 {
                [20, 22, 32, 255]
            } else {
                [0, 0, 0, 0]
            };
            rgba.extend(color);
        }
    }
    rgba
}
