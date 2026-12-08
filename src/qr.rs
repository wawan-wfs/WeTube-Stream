//! Pure-Rust QR code encoder (Byte mode, ECC-L, Versions 2–6).
//! Zero external crates; encodes pairing URIs up to 134 bytes cleanly.

const GF_EXP: [u8; 512] = {
    let mut table = [0u8; 512];
    let mut x: u16 = 1;
    let mut i = 0;
    while i < 255 {
        table[i] = x as u8;
        table[i + 255] = x as u8;
        x <<= 1;
        if x & 0x100 != 0 {
            x ^= 0x11d;
        }
        i += 1;
    }
    table[510] = table[0];
    table[511] = table[1];
    table
};

const GF_LOG: [u8; 256] = {
    let mut table = [0u8; 256];
    let mut x: u16 = 1;
    let mut i = 0;
    while i < 255 {
        table[x as usize] = i as u8;
        x <<= 1;
        if x & 0x100 != 0 {
            x ^= 0x11d;
        }
        i += 1;
    }
    table
};

fn gf_mul(a: u8, b: u8) -> u8 {
    if a == 0 || b == 0 {
        0
    } else {
        GF_EXP[GF_LOG[a as usize] as usize + GF_LOG[b as usize] as usize]
    }
}

fn rs_generator(ec_len: usize) -> Vec<u8> {
    let mut poly = vec![1u8];
    for &root in &GF_EXP[..ec_len] {
        let mut next = vec![0u8; poly.len() + 1];
        for j in 0..poly.len() {
            next[j] ^= poly[j];
            next[j + 1] ^= gf_mul(poly[j], root);
        }
        poly = next;
    }
    poly
}

fn rs_remainder(data: &[u8], ec_len: usize) -> Vec<u8> {
    let poly = rs_generator(ec_len);
    let mut rem = vec![0u8; ec_len];
    for &b in data {
        let factor = b ^ rem[0];
        rem.rotate_left(1);
        rem[ec_len - 1] = 0;
        for j in 0..ec_len {
            rem[j] ^= gf_mul(poly[j + 1], factor);
        }
    }
    rem
}

struct VersionSpec {
    version: usize,
    blocks: usize,
    data_per_block: usize,
    ec_per_block: usize,
    max_bytes: usize,
    align_second: usize,
}

// ISO/IEC 18004 ECC-L specs for Versions 2–6 (Byte mode).
const SPECS: &[VersionSpec] = &[
    VersionSpec {
        version: 2,
        blocks: 1,
        data_per_block: 34,
        ec_per_block: 10,
        max_bytes: 32,
        align_second: 18,
    },
    VersionSpec {
        version: 3,
        blocks: 1,
        data_per_block: 55,
        ec_per_block: 15,
        max_bytes: 53,
        align_second: 22,
    },
    VersionSpec {
        version: 4,
        blocks: 1,
        data_per_block: 80,
        ec_per_block: 20,
        max_bytes: 78,
        align_second: 26,
    },
    VersionSpec {
        version: 5,
        blocks: 1,
        data_per_block: 108,
        ec_per_block: 26,
        max_bytes: 106,
        align_second: 30,
    },
    VersionSpec {
        version: 6,
        blocks: 2,
        data_per_block: 68,
        ec_per_block: 18,
        max_bytes: 134,
        align_second: 34,
    },
];

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct QrCode {
    pub size: usize,
    pub modules: Vec<bool>,
}

impl QrCode {
    pub fn is_dark(&self, x: usize, y: usize) -> bool {
        if x >= self.size || y >= self.size {
            return false;
        }
        self.modules[y * self.size + x]
    }

    /// Renders the QR matrix to an RGBA image with an ISO 4-module white quiet zone.
    pub fn to_rgba_image(&self, scale: u32, quiet_modules: u32) -> image::RgbaImage {
        let scale = scale.max(1);
        let total_mods = self.size as u32 + quiet_modules * 2;
        let px_dim = total_mods * scale;
        let mut img =
            image::RgbaImage::from_pixel(px_dim, px_dim, image::Rgba([255, 255, 255, 255]));
        for y in 0..self.size {
            for x in 0..self.size {
                if self.is_dark(x, y) {
                    let ox = (x as u32 + quiet_modules) * scale;
                    let oy = (y as u32 + quiet_modules) * scale;
                    for dy in 0..scale {
                        for dx in 0..scale {
                            img.put_pixel(ox + dx, oy + dy, image::Rgba([0, 0, 0, 255]));
                        }
                    }
                }
            }
        }
        img
    }

    pub fn encode(data: &[u8]) -> Option<Self> {
        let spec = SPECS.iter().find(|s| data.len() <= s.max_bytes)?;
        let size = spec.version * 4 + 17;
        let total_data = spec.blocks * spec.data_per_block;

        // Build Byte-mode bit stream.
        let mut bits = Vec::with_capacity(total_data * 8);
        push_bits(&mut bits, 0b0100, 4);
        push_bits(&mut bits, data.len() as u32, 8);
        for &b in data {
            push_bits(&mut bits, b as u32, 8);
        }
        let max_bits = total_data * 8;
        let term = (max_bits - bits.len()).min(4);
        push_bits(&mut bits, 0, term);
        while bits.len() % 8 != 0 {
            bits.push(false);
        }
        let mut codewords = Vec::with_capacity(total_data);
        for chunk in bits.chunks(8) {
            let mut val = 0u8;
            for &bit in chunk {
                val = (val << 1) | u8::from(bit);
            }
            codewords.push(val);
        }
        let pads = [0xec_u8, 0x11_u8];
        let mut pad_i = 0;
        while codewords.len() < total_data {
            codewords.push(pads[pad_i % 2]);
            pad_i += 1;
        }

        // Split into blocks, compute ECC, interleave.
        let mut data_blocks = Vec::with_capacity(spec.blocks);
        let mut ec_blocks = Vec::with_capacity(spec.blocks);
        for b in 0..spec.blocks {
            let start = b * spec.data_per_block;
            let slice = &codewords[start..start + spec.data_per_block];
            data_blocks.push(slice);
            ec_blocks.push(rs_remainder(slice, spec.ec_per_block));
        }
        let mut stream = Vec::with_capacity(total_data + spec.blocks * spec.ec_per_block);
        for i in 0..spec.data_per_block {
            for blk in &data_blocks {
                stream.push(blk[i]);
            }
        }
        for i in 0..spec.ec_per_block {
            for ec in &ec_blocks {
                stream.push(ec[i]);
            }
        }

        // Base function patterns.
        let mut base = vec![false; size * size];
        let mut reserved = vec![false; size * size];
        place_finder(&mut base, &mut reserved, size, 0, 0);
        place_finder(&mut base, &mut reserved, size, size - 7, 0);
        place_finder(&mut base, &mut reserved, size, 0, size - 7);
        place_alignment(&mut base, &mut reserved, size, spec.align_second);
        place_timing(&mut base, &mut reserved, size);
        // Dark module
        let dark_y = 4 * spec.version + 9;
        set_fn(&mut base, &mut reserved, size, 8, dark_y, true);
        reserve_format(&mut reserved, size);

        // Place data bits (right-to-left 2-col zigzag, skipping col 6).
        let mut raw = base.clone();
        let mut bit_idx = 0usize;
        let total_stream_bits = stream.len() * 8;
        let mut col = (size as isize) - 1;
        let mut upward = true;
        while col > 0 {
            if col == 6 {
                col -= 1;
            }
            for step in 0..size {
                let row = if upward { size - 1 - step } else { step };
                for dx in 0..2 {
                    let x = (col as usize) - dx;
                    let idx = row * size + x;
                    if !reserved[idx] {
                        let bit = if bit_idx < total_stream_bits {
                            (stream[bit_idx / 8] >> (7 - (bit_idx % 8))) & 1 == 1
                        } else {
                            false
                        };
                        raw[idx] = bit;
                        bit_idx += 1;
                    }
                }
            }
            upward = !upward;
            col -= 2;
        }

        // Choose best mask (0..8) by QR penalty score.
        let mut best_mask = 0u8;
        let mut best_penalty = u32::MAX;
        let mut best_modules = Vec::new();
        for mask in 0..8u8 {
            let mut grid = raw.clone();
            apply_mask(&mut grid, &reserved, size, mask);
            place_format(&mut grid, size, mask);
            let penalty = penalty_score(&grid, size);
            if penalty < best_penalty {
                best_penalty = penalty;
                best_mask = mask;
                best_modules = grid;
            }
        }
        let _ = best_mask;
        Some(Self {
            size,
            modules: best_modules,
        })
    }
}

fn push_bits(out: &mut Vec<bool>, val: u32, count: usize) {
    for i in (0..count).rev() {
        out.push(((val >> i) & 1) == 1);
    }
}

fn set_fn(grid: &mut [bool], reserved: &mut [bool], size: usize, x: usize, y: usize, dark: bool) {
    let idx = y * size + x;
    grid[idx] = dark;
    reserved[idx] = true;
}

fn place_finder(grid: &mut [bool], reserved: &mut [bool], size: usize, ox: usize, oy: usize) {
    for dy in -1_isize..=7 {
        for dx in -1_isize..=7 {
            let x = ox as isize + dx;
            let y = oy as isize + dy;
            if x < 0 || y < 0 || x >= size as isize || y >= size as isize {
                continue;
            }
            let dark = if dx == -1 || dx == 7 || dy == -1 || dy == 7 {
                false
            } else if dx == 0 || dx == 6 || dy == 0 || dy == 6 {
                true
            } else {
                (2..=4).contains(&dx) && (2..=4).contains(&dy)
            };
            set_fn(grid, reserved, size, x as usize, y as usize, dark);
        }
    }
}

fn place_alignment(grid: &mut [bool], reserved: &mut [bool], size: usize, second: usize) {
    let coords = [6usize, second];
    for &cy in &coords {
        for &cx in &coords {
            let in_tl = cy <= 8 && cx <= 8;
            let in_tr = cy <= 8 && cx >= size - 8;
            let in_bl = cy >= size - 8 && cx <= 8;
            if in_tl || in_tr || in_bl {
                continue;
            }
            for dy in -2_isize..=2 {
                for dx in -2_isize..=2 {
                    let dark = dx.abs().max(dy.abs()) != 1;
                    set_fn(
                        grid,
                        reserved,
                        size,
                        (cx as isize + dx) as usize,
                        (cy as isize + dy) as usize,
                        dark,
                    );
                }
            }
        }
    }
}

fn place_timing(grid: &mut [bool], reserved: &mut [bool], size: usize) {
    for i in 8..(size - 8) {
        let dark = i % 2 == 0;
        if !reserved[6 * size + i] {
            set_fn(grid, reserved, size, i, 6, dark);
        }
        if !reserved[i * size + 6] {
            set_fn(grid, reserved, size, 6, i, dark);
        }
    }
}

fn reserve_format(reserved: &mut [bool], size: usize) {
    for i in 0..=8 {
        if i != 6 {
            reserved[8 * size + i] = true;
            reserved[i * size + 8] = true;
        }
    }
    for i in 0..7 {
        reserved[(size - 1 - i) * size + 8] = true;
    }
    for i in 0..8 {
        reserved[8 * size + (size - 8 + i)] = true;
    }
}

fn apply_mask(grid: &mut [bool], reserved: &[bool], size: usize, mask: u8) {
    for r in 0..size {
        for c in 0..size {
            let idx = r * size + c;
            if reserved[idx] {
                continue;
            }
            let flip = match mask {
                0 => (r + c) % 2 == 0,
                1 => r % 2 == 0,
                2 => c % 3 == 0,
                3 => (r + c) % 3 == 0,
                4 => (r / 2 + c / 3) % 2 == 0,
                5 => ((r * c) % 2) + ((r * c) % 3) == 0,
                6 => (((r * c) % 2) + ((r * c) % 3)) % 2 == 0,
                _ => (((r + c) % 2) + ((r * c) % 3)) % 2 == 0,
            };
            if flip {
                grid[idx] = !grid[idx];
            }
        }
    }
}

fn format_bits_ecc_l(mask: u8) -> u16 {
    // ECC level L = 01; 5 data bits = (0b01 << 3) | mask.
    let data = ((0b01_u16) << 3) | (mask as u16 & 0b111);
    let mut rem = data << 10;
    let poly = 0b101_0011_0111_u16;
    for shift in (10..=14).rev() {
        if (rem >> shift) & 1 == 1 {
            rem ^= poly << (shift - 10);
        }
    }
    ((data << 10) | rem) ^ 0b101_0100_0001_0010_u16
}

fn place_format(grid: &mut [bool], size: usize, mask: u8) {
    let bits = format_bits_ecc_l(mask);
    let bit = |i: usize| ((bits >> i) & 1) == 1;
    // Around top-left finder
    let tl_coords = [
        (0, 8),
        (1, 8),
        (2, 8),
        (3, 8),
        (4, 8),
        (5, 8),
        (7, 8),
        (8, 8),
        (8, 7),
        (8, 5),
        (8, 4),
        (8, 3),
        (8, 2),
        (8, 1),
        (8, 0),
    ];
    for (i, &(x, y)) in tl_coords.iter().enumerate() {
        grid[y * size + x] = bit(14 - i);
    }
    // Bottom-left (bits 14..8 upward) + Top-right (bits 7..0 left-to-right)
    for i in 0..7 {
        grid[(size - 1 - i) * size + 8] = bit(14 - i);
    }
    for i in 0..8 {
        grid[8 * size + (size - 8 + i)] = bit(7 - i);
    }
}

fn penalty_score(grid: &[bool], size: usize) -> u32 {
    let mut score = 0u32;
    for r in 0..size {
        let mut run = 1u32;
        for c in 1..size {
            if grid[r * size + c] == grid[r * size + c - 1] {
                run += 1;
                if run == 5 {
                    score += 3;
                } else if run > 5 {
                    score += 1;
                }
            } else {
                run = 1;
            }
        }
    }
    for c in 0..size {
        let mut run = 1u32;
        for r in 1..size {
            if grid[r * size + c] == grid[(r - 1) * size + c] {
                run += 1;
                if run == 5 {
                    score += 3;
                } else if run > 5 {
                    score += 1;
                }
            } else {
                run = 1;
            }
        }
    }
    for r in 0..(size - 1) {
        for c in 0..(size - 1) {
            let v = grid[r * size + c];
            if grid[r * size + c + 1] == v
                && grid[(r + 1) * size + c] == v
                && grid[(r + 1) * size + c + 1] == v
            {
                score += 3;
            }
        }
    }
    score
}

#[cfg(test)]
mod tests {
    use super::QrCode;

    #[test]
    fn encodes_pairing_uris_across_versions() {
        let short = b"wetube://pair?host=10.0.2.2&port=38422";
        let qr2 = QrCode::encode(short).expect("short URI encodes");
        assert_eq!(qr2.size, 29); // Version 3 (39 bytes > 32 V2 cap)
        assert!(qr2.is_dark(0, 0));
        assert!(qr2.is_dark(6, 6));
        assert!(!qr2.is_dark(7, 7));

        let medium = b"wetube://pair?host=192.168.1.105&port=38422&pin=123456&name=WeTube%20Desktop%20LivingRoom";
        let qr_med = QrCode::encode(medium).expect("medium URI encodes");
        assert_eq!(qr_med.size, 37); // Version 5 (83 bytes <= 106)
        assert!(qr_med.is_dark(qr_med.size - 1, 0));
        assert!(qr_med.is_dark(0, qr_med.size - 1));

        let long_uri = vec![b'a'; 120];
        let qr6 = QrCode::encode(&long_uri).expect("120 bytes encodes in V6");
        assert_eq!(qr6.size, 41);
    }

    #[test]
    fn format_info_matches_iso_vector_and_rejects_oversize() {
        assert_eq!(super::format_bits_ecc_l(0), 0x77c4);
        let too_long = vec![b'x'; 135];
        assert!(QrCode::encode(&too_long).is_none());

        let qr = QrCode::encode(b"wetube://pair?host=192.168.1.10&port=38422&pin=123456").unwrap();
        let img = qr.to_rgba_image(4, 4);
        let expected_dim = (qr.size as u32 + 8) * 4;
        assert_eq!(img.width(), expected_dim);
        assert_eq!(img.height(), expected_dim);
        // Quiet zone corner must be solid white
        assert_eq!(img.get_pixel(0, 0).0, [255, 255, 255, 255]);
        // Finder top-left module (offset by 4*4 = 16px) must be solid black
        assert_eq!(img.get_pixel(16, 16).0, [0, 0, 0, 255]);
    }
}
