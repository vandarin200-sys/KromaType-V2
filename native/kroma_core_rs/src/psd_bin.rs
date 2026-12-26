//! Pure Rust binary codec utilities (Adobe PackBits RLE encode/decode, PSD header validation)
//! and DiffValidator parity metrics (PSNR, RMSE, approx CIE ΔE76, thermal heatmap).

/// Decodes Adobe PackBits RLE (PSD compression = 1) into a buffer of length `dest_len`.
pub fn decode_packbits(src: &[u8], dest_len: usize) -> Vec<u8> {
    let mut out = vec![0u8; dest_len];
    let mut si = 0usize;
    let mut di = 0usize;
    while si < src.len() && di < dest_len {
        let header = src[si] as i8;
        si += 1;
        if header >= 0 {
            let count = (header as usize) + 1;
            let take = count.min(src.len() - si).min(dest_len - di);
            out[di..di + take].copy_from_slice(&src[si..si + take]);
            si += take;
            di += take;
        } else if header > -128 {
            let count = (1 - header as i32) as usize;
            if si >= src.len() {
                break;
            }
            let val = src[si];
            si += 1;
            let take = count.min(dest_len - di);
            for b in &mut out[di..di + take] {
                *b = val;
            }
            di += take;
        }
    }
    out
}

/// Encodes raw bytes using Adobe PackBits RLE for PSD/PSB export.
pub fn encode_packbits(src: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(src.len());
    let mut i = 0;
    while i < src.len() {
        let mut run = 1;
        while i + run < src.len() && run < 128 && src[i + run] == src[i] {
            run += 1;
        }
        if run >= 3 {
            out.push((1i32 - run as i32) as i8 as u8);
            out.push(src[i]);
            i += run;
            continue;
        }
        let start = i;
        while i < src.len() && (i - start) < 128 {
            let mut ahead = 1;
            while i + ahead < src.len() && ahead < 3 && src[i + ahead] == src[i] {
                ahead += 1;
            }
            if ahead == 3 && i > start {
                break;
            }
            i += 1;
        }
        let lit_len = i - start;
        out.push((lit_len - 1) as u8);
        out.extend_from_slice(&src[start..i]);
    }
    out
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PsdHeaderSummary {
    pub version: u16,
    pub channels: u16,
    pub height: u32,
    pub width: u32,
    pub depth: u16,
    pub color_mode: u16,
}

/// Validates a PSD/PSB 26-byte header (`8BPS`).
pub fn parse_psd_header(bytes: &[u8]) -> Option<PsdHeaderSummary> {
    if bytes.len() < 26 || &bytes[0..4] != b"8BPS" {
        return None;
    }
    let version = u16::from_be_bytes([bytes[4], bytes[5]]);
    if version != 1 && version != 2 {
        return None;
    }
    Some(PsdHeaderSummary {
        version,
        channels: u16::from_be_bytes([bytes[12], bytes[13]]),
        height: u32::from_be_bytes([bytes[14], bytes[15], bytes[16], bytes[17]]),
        width: u32::from_be_bytes([bytes[18], bytes[19], bytes[20], bytes[21]]),
        depth: u16::from_be_bytes([bytes[22], bytes[23]]),
        color_mode: u16::from_be_bytes([bytes[24], bytes[25]]),
    })
}

pub struct DiffMetrics {
    pub psnr_db: f64,
    pub rmse: f64,
    pub mean_delta_e: f64,
    pub max_channel_delta: i32,
    pub match_percent: f64,
}

/// Compares two equal-length ARGB images and writes thermal heatmap ARGB pixels into `out_heat`.
pub fn compare_images(rendered: &[i32], reference: &[i32], out_heat: &mut [i32]) -> DiffMetrics {
    let n = rendered.len().min(reference.len()).min(out_heat.len());
    if n == 0 {
        return DiffMetrics {
            psnr_db: 99.9,
            rmse: 0.0,
            mean_delta_e: 0.0,
            max_channel_delta: 0,
            match_percent: 100.0,
        };
    }
    let mut sum_sq = 0.0_f64;
    let mut sum_de = 0.0_f64;
    let mut max_delta = 0_i32;
    let mut close_pixels = 0_usize;

    for i in 0..n {
        let a = rendered[i] as u32;
        let b = reference[i] as u32;
        let ra = ((a >> 16) & 0xFF) as i32;
        let ga = ((a >> 8) & 0xFF) as i32;
        let ba = (a & 0xFF) as i32;
        let rb = ((b >> 16) & 0xFF) as i32;
        let gb = ((b >> 8) & 0xFF) as i32;
        let bb = (b & 0xFF) as i32;

        let dr = (ra - rb).abs();
        let dg = (ga - gb).abs();
        let db = (ba - bb).abs();
        let px_max = dr.max(dg.max(db));
        if px_max > max_delta {
            max_delta = px_max;
        }
        if px_max <= 4 {
            close_pixels += 1;
        }
        sum_sq += (dr * dr + dg * dg + db * db) as f64 / 3.0;
        let rm = (ra + rb) as f64 * 0.5;
        let de = ((2.0 + rm / 256.0) * (dr * dr) as f64
            + 4.0 * (dg * dg) as f64
            + (2.0 + (255.0 - rm) / 256.0) * (db * db) as f64)
            .sqrt()
            / 7.65;
        sum_de += de;

        let mag = (px_max * 3).clamp(0, 255);
        let heat = if px_max <= 2 {
            (180u32 << 24) | (14u32 << 16) | (18u32 << 8) | 22u32
        } else if mag < 120 {
            let hr = ((mag as f32 * 1.4) as i32).clamp(0, 255) as u32;
            let hg = ((mag as f32 * 0.9) as i32).clamp(0, 255) as u32;
            (220u32 << 24) | (hr << 16) | (hg << 8) | 34u32
        } else {
            let hg = (255 - mag).clamp(45, 160) as u32;
            (235u32 << 24) | (210u32 << 16) | (hg << 8) | 62u32
        };
        out_heat[i] = heat as i32;
    }

    let mse = sum_sq / n as f64;
    let rmse = mse.sqrt();
    let psnr_db = if mse < 1e-6 {
        99.9
    } else {
        (20.0 * (255.0 / rmse).log10()).clamp(0.0, 99.9)
    };
    DiffMetrics {
        psnr_db,
        rmse,
        mean_delta_e: sum_de / n as f64,
        max_channel_delta: max_delta,
        match_percent: (close_pixels as f64 * 100.0) / n as f64,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn packbits_round_trips() {
        let data = b"AAAAAAABBCDEFGGGGGGGGGG";
        let enc = encode_packbits(data);
        let dec = decode_packbits(&enc, data.len());
        assert_eq!(dec.as_slice(), data);
    }

    #[test]
    fn diff_validator_reports_perfect_match() {
        let img = vec![0xFF112233u32 as i32; 64];
        let mut heat = vec![0i32; 64];
        let m = compare_images(&img, &img, &mut heat);
        assert!((m.psnr_db - 99.9).abs() < 1e-4);
        assert_eq!(m.max_channel_delta, 0);
        assert!((m.match_percent - 100.0).abs() < 1e-4);
    }
}
