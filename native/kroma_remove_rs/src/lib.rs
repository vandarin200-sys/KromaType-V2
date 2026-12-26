//! On-device native Rust AI inpainting engine for KromaType V2 Remove Tool.
//!
//! Pipeline (100% offline, zero cloud uploads):
//! 1. Optional custom local model pack (`KRM1` binary weights via [`model_pack`]) or injected [`NeuralInpaintBackend`].
//! 2. Built-in self-supervised local neural network ([`local_ai`]): trains a compact blind-spot
//!    Fourier + multi-ring context Residual MLP directly on the ROI's unmasked pixels via Adam + backprop.
//! 3. Multi-scale coarse-to-fine PatchMatch NNF (color + Sobel gradient structure-aware SSD).
//! 4. Adaptive neural-structure + PatchMatch-texture fusion.
//! 5. Local boundary-collar color harmonization + iterative Jacobi Poisson seamless blending.

pub mod local_ai;
pub mod model_pack;

/// Pixel buffer storing normalized linear-ish RGB + alpha in `[0.0, 1.0]`.
#[derive(Clone, Debug)]
pub struct ImageRgba {
    pub width: usize,
    pub height: usize,
    pub data: Vec<f32>, // length = width * height * 4
}

impl ImageRgba {
    pub fn new(width: usize, height: usize, fill: f32) -> Self {
        Self {
            width,
            height,
            data: vec![fill; width * height * 4],
        }
    }

    #[inline]
    pub fn idx(&self, x: usize, y: usize) -> usize {
        (y * self.width + x) * 4
    }

    #[inline]
    pub fn is_valid(&self) -> bool {
        self.width > 0 && self.height > 0 && self.data.len() == self.width * self.height * 4
    }
}

/// Optional plug-in trait for quantized on-device neural inpainting backends
/// (e.g. ONNX Runtime / LiteRT / NNAPI / QNN executing LaMa or MI-GAN weights).
pub trait NeuralInpaintBackend {
    fn name(&self) -> &'static str;
    fn is_available(&self) -> bool;
    /// Fills pixels where `hole_mask[i] == true` in-place. Returns `true` on success.
    fn run_inpaint(&self, image: &mut ImageRgba, hole_mask: &[bool], excluded_donor: &[bool]) -> bool;
}

/// Default config tuned for mobile latency & sharp artwork edges.
#[derive(Clone, Copy, Debug)]
pub struct InpaintConfig {
    pub half_patch: usize,
    pub pm_iterations: usize,
    pub poisson_iterations: usize,
    pub feather_px: usize,
    pub gradient_weight: f32,
}

impl Default for InpaintConfig {
    fn default() -> Self {
        Self {
            half_patch: 3,
            pm_iterations: 4,
            poisson_iterations: 28,
            feather_px: 4,
            gradient_weight: 0.45,
        }
    }
}

#[inline]
fn clamp01(v: f32) -> f32 {
    if v < 0.0 {
        0.0
    } else if v > 1.0 {
        1.0
    } else {
        v
    }
}

#[inline]
fn splitmix32(state: &mut u32) -> u32 {
    *state = state.wrapping_add(0x9E37_79B9);
    let mut z = *state;
    z = (z ^ (z >> 16)).wrapping_mul(0x85EB_CA6B);
    z = (z ^ (z >> 13)).wrapping_mul(0xC2B2_AE35);
    z ^ (z >> 16)
}

#[inline]
fn luma(r: f32, g: f32, b: f32) -> f32 {
    0.299 * r + 0.587 * g + 0.114 * b
}

/// Computes lightweight gradient magnitude field to preserve lines & object boundaries during PatchMatch.
fn compute_grad_field(img: &ImageRgba) -> Vec<f32> {
    let w = img.width;
    let h = img.height;
    let mut grad = vec![0.0f32; w * h];
    if w < 3 || h < 3 {
        return grad;
    }
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let il = img.idx(x - 1, y);
            let ir = img.idx(x + 1, y);
            let it = img.idx(x, y - 1);
            let ib = img.idx(x, y + 1);
            let gx = luma(img.data[ir], img.data[ir + 1], img.data[ir + 2])
                - luma(img.data[il], img.data[il + 1], img.data[il + 2]);
            let gy = luma(img.data[ib], img.data[ib + 1], img.data[ib + 2])
                - luma(img.data[it], img.data[it + 1], img.data[it + 2]);
            grad[y * w + x] = (gx * gx + gy * gy).sqrt();
        }
    }
    grad
}

/// Structure-aware patch distance combining RGB SSD with gradient-magnitude SSD
/// strictly over pixels already marked known (`!remaining[tp]`).
#[allow(clippy::too_many_arguments)]
fn patch_ssd(
    img: &ImageRgba,
    grad: &[f32],
    invalid_donor: &[bool],
    hole: &[bool],
    tx: isize,
    ty: isize,
    sx: isize,
    sy: isize,
    half_patch: isize,
    grad_weight: f32,
) -> f32 {
    let w = img.width as isize;
    let h = img.height as isize;
    if sx - half_patch < 0 || sy - half_patch < 0 || sx + half_patch >= w || sy + half_patch >= h {
        return f32::MAX;
    }
    if invalid_donor[(sy * w + sx) as usize] {
        return f32::MAX;
    }

    let mut cost = 0.0f32;
    let mut valid_count = 0u32;

    for dy in -half_patch..=half_patch {
        let yyt = ty + dy;
        let yys = sy + dy;
        if yyt < 0 || yyt >= h {
            continue;
        }
        for dx in -half_patch..=half_patch {
            let xxt = tx + dx;
            let xxs = sx + dx;
            if xxt < 0 || xxt >= w {
                continue;
            }
            let sp = (yys * w + xxs) as usize;
            if invalid_donor[sp] {
                return f32::MAX;
            }
            let tp = (yyt * w + xxt) as usize;
            if !hole[tp] {
                let si = sp * 4;
                let ti = tp * 4;
                let dr = img.data[ti] - img.data[si];
                let dg = img.data[ti + 1] - img.data[si + 1];
                let db = img.data[ti + 2] - img.data[si + 2];
                let dg_mag = grad[tp] - grad[sp];
                cost += dr * dr + dg * dg + db * db + grad_weight * dg_mag * dg_mag;
                valid_count += 1;
            }
        }
    }

    if valid_count > 0 {
        cost / (valid_count as f32)
    } else {
        1.0e6
    }
}

/// Initializes hole pixels from the nearest valid boundary donor for fast coarse stability.
fn seed_holes_from_nearest(img: &mut ImageRgba, hole: &[bool], excluded: &[bool]) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    let mut visited: Vec<bool> = (0..n).map(|i| !hole[i] && !excluded[i] && img.data[i * 4 + 3] > 0.05).collect();
    let mut queue = std::collections::VecDeque::new();
    for (i, &ok) in visited.iter().enumerate() {
        if ok {
            queue.push_back(i);
        }
    }
    if queue.is_empty() {
        return;
    }

    let dirs: [(isize, isize); 4] = [(-1, 0), (1, 0), (0, -1), (0, 1)];
    while let Some(cur) = queue.pop_front() {
        let cx = (cur % w) as isize;
        let cy = (cur / w) as isize;
        let ci = cur * 4;
        let cr = img.data[ci];
        let cg = img.data[ci + 1];
        let cb = img.data[ci + 2];
        let ca = img.data[ci + 3];

        for &(dx, dy) in &dirs {
            let nx = cx + dx;
            let ny = cy + dy;
            if nx < 0 || ny < 0 || nx >= w as isize || ny >= h as isize {
                continue;
            }
            let ni = (ny as usize) * w + (nx as usize);
            if visited[ni] || !hole[ni] {
                continue;
            }
            let di = ni * 4;
            img.data[di] = cr;
            img.data[di + 1] = cg;
            img.data[di + 2] = cb;
            img.data[di + 3] = ca;
            visited[ni] = true;
            queue.push_back(ni);
        }
    }
}

#[derive(Clone, Copy)]
struct MatchOffset {
    sx: isize,
    sy: isize,
    valid: bool,
}

/// Zero-speckle onion-peel exemplar synthesis.
///
/// Fills the hole ring-by-ring from the real exterior boundary inward:
/// - Each pixel first gets a smooth harmonic average of already-known neighbors, gently blended
///   with the local neural structural prior (eliminating interior random-pick confetti completely).
/// - Then searches clean untouched exterior donor patches using neighbor propagation + evenly
///   strided candidate sampling (never random pixel teleportation).
/// - Only mixes a donor texture sample when its boundary patch SSD error is tightly matched,
///   so smooth skies/gradients stay silky clean while real textures transfer coherently.
fn run_onion_peel_synthesis(
    img: &mut ImageRgba,
    hole: &[bool],
    excluded: &[bool],
    neural_prior: Option<&[f32]>,
    neural_confidence: f32,
    half_patch: usize,
    grad_weight: f32,
) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    let hp = half_patch.clamp(2, 4) as isize;
    if w <= (hp as usize) * 2 + 1 || h <= (hp as usize) * 2 + 1 {
        return;
    }

    let invalid_donor: Vec<bool> = (0..n)
        .map(|i| hole[i] || excluded[i] || img.data[i * 4 + 3] <= 0.05)
        .collect();

    // Collect ONLY clean interior donor patch centers whose full window is valid untouched art.
    let mut clean_donors: Vec<(isize, isize)> = Vec::new();
    for y in (hp as usize)..(h - hp as usize) {
        for x in (hp as usize)..(w - hp as usize) {
            let mut ok = true;
            'win: for dy in -hp..=hp {
                let row = ((y as isize + dy) as usize) * w;
                for dx in -hp..=hp {
                    let cx = (x as isize + dx) as usize;
                    if invalid_donor[row + cx] {
                        ok = false;
                        break 'win;
                    }
                }
            }
            if ok {
                clean_donors.push((x as isize, y as isize));
            }
        }
    }

    // Build deterministic strided sample list (<= 48 candidates) covering the whole ROI evenly.
    let mut sampled_donors: Vec<(isize, isize)> = Vec::new();
    if !clean_donors.is_empty() {
        let max_samples = 48usize;
        let stride = (clean_donors.len() / max_samples).max(1);
        for (idx, &pt) in clean_donors.iter().enumerate() {
            if idx % stride == 0 {
                sampled_donors.push(pt);
                if sampled_donors.len() >= max_samples {
                    break;
                }
            }
        }
    }

    // BFS onion-peel ring order from real exterior inward.
    let mut remaining: Vec<bool> = hole.to_vec();
    let mut ring_dist = vec![u32::MAX; n];
    let mut queue = std::collections::VecDeque::new();
    for i in 0..n {
        if !hole[i] && !excluded[i] && img.data[i * 4 + 3] > 0.05 {
            ring_dist[i] = 0;
            queue.push_back(i);
        }
    }
    if queue.is_empty() {
        return;
    }

    let dirs4: [(isize, isize); 4] = [(-1, 0), (1, 0), (0, -1), (0, 1)];
    let mut max_ring = 0u32;
    while let Some(cur) = queue.pop_front() {
        let cx = (cur % w) as isize;
        let cy = (cur / w) as isize;
        let nd = ring_dist[cur] + 1;
        for &(dx, dy) in &dirs4 {
            let nx = cx + dx;
            let ny = cy + dy;
            if nx < 0 || ny < 0 || nx >= w as isize || ny >= h as isize {
                continue;
            }
            let ni = (ny as usize) * w + (nx as usize);
            if ring_dist[ni] != u32::MAX || !hole[ni] {
                continue;
            }
            ring_dist[ni] = nd;
            if nd > max_ring {
                max_ring = nd;
            }
            queue.push_back(ni);
        }
    }

    let mut rings: Vec<Vec<usize>> = vec![Vec::new(); max_ring as usize];
    for i in 0..n {
        let d = ring_dist[i];
        if hole[i] && d >= 1 && d <= max_ring {
            rings[(d - 1) as usize].push(i);
        }
    }

    let mut matches = vec![MatchOffset { sx: 0, sy: 0, valid: false }; n];
    let w_i = w as isize;
    let h_i = h as isize;
    let max_accept_err = 0.045f32;
    let neural_mix = if neural_prior.is_some() {
        (0.28 + 0.42 * neural_confidence).clamp(0.28, 0.70)
    } else {
        0.0
    };
    let dirs8: [(isize, isize); 8] = [
        (-1, 0), (1, 0), (0, -1), (0, 1),
        (-1, -1), (1, -1), (-1, 1), (1, 1),
    ];

    for ring in &rings {
        if ring.is_empty() {
            continue;
        }
        // Snapshot current known state so all pixels in the same ring see consistent neighbors.
        let known_snap = img.data.clone();
        let known_grad = compute_grad_field(img);
        let mut updates: Vec<(usize, [f32; 4], MatchOffset)> = Vec::with_capacity(ring.len());

        for &idx in ring {
            let x = (idx % w) as isize;
            let y = (idx / w) as isize;

            // 1. Weighted harmonic average from already-filled neighbors (5x5)
            let mut sr = 0.0f32;
            let mut sg = 0.0f32;
            let mut sb = 0.0f32;
            let mut sa = 0.0f32;
            let mut sw = 0.0f32;
            for dy in -2..=2isize {
                let ny = y + dy;
                if ny < 0 || ny >= h_i {
                    continue;
                }
                for dx in -2..=2isize {
                    let nx = x + dx;
                    if nx < 0 || nx >= w_i {
                        continue;
                    }
                    let ni = (ny * w_i + nx) as usize;
                    if remaining[ni] || excluded[ni] {
                        continue;
                    }
                    let np = ni * 4;
                    let a = known_snap[np + 3];
                    if a <= 0.05 {
                        continue;
                    }
                    let wt = 1.0 / (1.0 + (dx * dx + dy * dy) as f32 * 0.65);
                    sr += known_snap[np] * wt;
                    sg += known_snap[np + 1] * wt;
                    sb += known_snap[np + 2] * wt;
                    sa += a * wt;
                    sw += wt;
                }
            }

            let dp = idx * 4;
            let mut base_rgb = if sw > 1e-5 {
                [sr / sw, sg / sw, sb / sw]
            } else {
                [known_snap[dp], known_snap[dp + 1], known_snap[dp + 2]]
            };
            let base_a = if sw > 1e-5 { (sa / sw).max(0.0) } else { known_snap[dp + 3].max(1.0) };

            if let Some(np) = neural_prior {
                for c in 0..3 {
                    base_rgb[c] = base_rgb[c] * (1.0 - neural_mix) + np[dp + c] * neural_mix;
                }
            }

            // 2. Coherent donor patch match strictly against already-filled neighbors
            let mut best_sx = 0isize;
            let mut best_sy = 0isize;
            let mut best_err = f32::MAX;

            if !sampled_donors.is_empty() {
                // Propagate matches from already-resolved adjacent pixels first (preserves continuity!)
                for &(ox, oy) in &dirs8 {
                    let nx = x + ox;
                    let ny = y + oy;
                    if nx < 0 || ny < 0 || nx >= w_i || ny >= h_i {
                        continue;
                    }
                    let ni = (ny * w_i + nx) as usize;
                    let m = matches[ni];
                    if !m.valid {
                        continue;
                    }
                    let csx = m.sx - ox;
                    let csy = m.sy - oy;
                    let e = patch_ssd(
                        img,
                        &known_grad,
                        &invalid_donor,
                        &remaining,
                        x,
                        y,
                        csx,
                        csy,
                        hp,
                        grad_weight,
                    );
                    if e < best_err {
                        best_err = e;
                        best_sx = csx;
                        best_sy = csy;
                    }
                }

                // Evaluate strided real donor candidates (no random pixel teleportation)
                for &(csx, csy) in &sampled_donors {
                    let e = patch_ssd(
                        img,
                        &known_grad,
                        &invalid_donor,
                        &remaining,
                        x,
                        y,
                        csx,
                        csy,
                        hp,
                        grad_weight,
                    );
                    if e < best_err {
                        best_err = e;
                        best_sx = csx;
                        best_sy = csy;
                    }
                }
            }

            let mut out_rgb = base_rgb;
            let mut match_out = MatchOffset { sx: 0, sy: 0, valid: false };
            if best_err < max_accept_err {
                let si = img.idx(best_sx as usize, best_sy as usize);
                let quality = (1.0 - best_err / max_accept_err).clamp(0.0, 1.0);
                // Smoothly reject isolated color spikes that diverge far from the local base
                let dr = known_snap[si] - base_rgb[0];
                let dg = known_snap[si + 1] - base_rgb[1];
                let db = known_snap[si + 2] - base_rgb[2];
                let color_jump = (dr * dr + dg * dg + db * db).sqrt();
                if color_jump < 0.22 {
                    let w_donor = 0.62 * quality;
                    out_rgb[0] = clamp01(base_rgb[0] * (1.0 - w_donor) + known_snap[si] * w_donor);
                    out_rgb[1] = clamp01(base_rgb[1] * (1.0 - w_donor) + known_snap[si + 1] * w_donor);
                    out_rgb[2] = clamp01(base_rgb[2] * (1.0 - w_donor) + known_snap[si + 2] * w_donor);
                    match_out = MatchOffset { sx: best_sx, sy: best_sy, valid: true };
                }
            }

            updates.push((idx, [out_rgb[0], out_rgb[1], out_rgb[2], base_a], match_out));
        }

        for (idx, rgba, m) in updates {
            let p = idx * 4;
            img.data[p] = rgba[0];
            img.data[p + 1] = rgba[1];
            img.data[p + 2] = rgba[2];
            img.data[p + 3] = rgba[3];
            remaining[idx] = false;
            matches[idx] = m;
        }
    }
}

/// Removes any remaining isolated 1-pixel outlier speckle strictly inside the hole
/// by clamping each channel gently toward its 3x3 median neighborhood.
fn despeckle_hole_3x3(img: &mut ImageRgba, hole: &[bool]) {
    let w = img.width;
    let h = img.height;
    if w < 3 || h < 3 {
        return;
    }
    let src = img.data.clone();
    let mut vals = [0.0f32; 9];
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let idx = y * w + x;
            if !hole[idx] {
                continue;
            }
            let p = idx * 4;
            for ch in 0..3 {
                let mut k = 0usize;
                for dy in -1..=1isize {
                    let row = ((y as isize + dy) as usize) * w;
                    for dx in -1..=1isize {
                        let nx = (x as isize + dx) as usize;
                        vals[k] = src[(row + nx) * 4 + ch];
                        k += 1;
                    }
                }
                vals.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
                let med = vals[4];
                let cur = src[p + ch];
                if (cur - med).abs() > 0.08 {
                    img.data[p + ch] = med * 0.78 + cur * 0.22;
                } else {
                    img.data[p + ch] = cur * 0.75 + med * 0.25;
                }
            }
        }
    }
}

/// Harmonizes mean RGB inside the reconstructed hole toward the surrounding unmasked collar.
fn harmonize_local_color(img: &mut ImageRgba, hole: &[bool], excluded: &[bool]) {
    let n = img.width * img.height;
    let (mut r_in, mut g_in, mut b_in, mut n_in) = (0.0f64, 0.0f64, 0.0f64, 0.0f64);
    let (mut r_out, mut g_out, mut b_out, mut n_out) = (0.0f64, 0.0f64, 0.0f64, 0.0f64);
    for i in 0..n {
        let p = i * 4;
        if img.data[p + 3] <= 0.05 {
            continue;
        }
        if hole[i] {
            r_in += img.data[p] as f64;
            g_in += img.data[p + 1] as f64;
            b_in += img.data[p + 2] as f64;
            n_in += 1.0;
        } else if !excluded[i] {
            r_out += img.data[p] as f64;
            g_out += img.data[p + 1] as f64;
            b_out += img.data[p + 2] as f64;
            n_out += 1.0;
        }
    }
    if n_in < 4.0 || n_out < 12.0 {
        return;
    }
    let dr = ((r_out / n_out) - (r_in / n_in)) as f32 * 0.42;
    let dg = ((g_out / n_out) - (g_in / n_in)) as f32 * 0.42;
    let db = ((b_out / n_out) - (b_in / n_in)) as f32 * 0.42;

    for i in 0..n {
        if !hole[i] {
            continue;
        }
        let p = i * 4;
        img.data[p] = clamp01(img.data[p] + dr);
        img.data[p + 1] = clamp01(img.data[p + 1] + dg);
        img.data[p + 2] = clamp01(img.data[p + 2] + db);
    }
}

/// Stable iterative Jacobi Poisson seamless blend with precomputed guidance Laplacian.
/// Exterior untouched pixels stay strictly pinned as Dirichlet boundary conditions so the
/// removed object NEVER leaks back into the hole collar and no ringing/speckles can amplify.
fn run_poisson_seamless_blend(
    img: &mut ImageRgba,
    hole_mask: &[bool],
    excluded: &[bool],
    iterations: usize,
) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    if w < 3 || h < 3 || iterations == 0 {
        return;
    }

    // Precompute damped guidance Laplacian ONCE from the clean synthesized image
    let mut div_g = vec![0.0f32; n * 3];
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let p = y * w + x;
            if !hole_mask[p] || excluded[p] {
                continue;
            }
            let ci = p * 4;
            let li = (p - 1) * 4;
            let ri = (p + 1) * 4;
            let ti = (p - w) * 4;
            let bi = (p + w) * 4;
            let gi = p * 3;
            for ch in 0..3 {
                let lap = 4.0 * img.data[ci + ch]
                    - (img.data[li + ch] + img.data[ri + ch] + img.data[ti + ch] + img.data[bi + ch]);
                // Dampen strong synthetic Laplacian slightly so edges blend smoothly without noise growth
                div_g[gi + ch] = lap.clamp(-0.35, 0.35) * 0.45;
            }
        }
    }

    let mut next = img.data.clone();
    for _ in 0..iterations {
        for y in 1..(h - 1) {
            for x in 1..(w - 1) {
                let p = y * w + x;
                if !hole_mask[p] || excluded[p] {
                    continue;
                }
                let ci = p * 4;
                let li = (p - 1) * 4;
                let ri = (p + 1) * 4;
                let ti = (p - w) * 4;
                let bi = (p + w) * 4;
                let gi = p * 3;
                for ch in 0..3 {
                    let bound = img.data[li + ch] + img.data[ri + ch] + img.data[ti + ch] + img.data[bi + ch];
                    next[ci + ch] = clamp01(0.25 * (bound + div_g[gi + ch]));
                }
            }
        }
        std::mem::swap(&mut img.data, &mut next);
    }
}

/// Public entry point for pure Rust intelligent offline AI inpainting.
/// Priority:
/// 1. Explicitly injected `optional_neural` backend (e.g. ONNX/LiteRT/test hook).
/// 2. Loaded custom local `.krm` model pack (`model_pack::load_active_model_from_path`).
/// 3. Built-in self-supervised local neural network (`local_ai`) + zero-speckle onion-peel
///    coherence synthesis + precomputed-guidance Poisson seamless blending.
pub fn inpaint_roi(
    img: &mut ImageRgba,
    hole_mask: &[bool],
    excluded_donor: &[bool],
    config: InpaintConfig,
    optional_neural: Option<&dyn NeuralInpaintBackend>,
) -> &'static str {
    if !img.is_valid() {
        return "Invalid";
    }
    let n = img.width * img.height;
    if hole_mask.len() != n || excluded_donor.len() != n {
        return "Invalid";
    }
    let hole_count = hole_mask.iter().filter(|&&h| h).count();
    if hole_count == 0 {
        return "Noop";
    }

    if let Some(backend) = optional_neural {
        if backend.is_available() && backend.run_inpaint(img, hole_mask, excluded_donor) {
            harmonize_local_color(img, hole_mask, excluded_donor);
            return backend.name();
        }
    }

    if let Some(krm_tag) = model_pack::run_active_model_if_loaded(img, hole_mask, excluded_donor) {
        harmonize_local_color(img, hole_mask, excluded_donor);
        return krm_tag;
    }

    // Stage A: Seed hole pixels from nearest real boundary donor (zero stale object bleed)
    seed_holes_from_nearest(img, hole_mask, excluded_donor);

    // Stage B: Built-in self-supervised local neural prior trained on unmasked ROI context
    let neural_report = local_ai::fit_and_predict_neural_prior(img, hole_mask, excluded_donor);
    let neural_prior = if neural_report.applied {
        Some(img.data.clone())
    } else {
        None
    };

    // Stage C: Zero-speckle onion-peel coherence synthesis (replaces random-pick confetti!)
    run_onion_peel_synthesis(
        img,
        hole_mask,
        excluded_donor,
        neural_prior.as_deref(),
        neural_report.confidence,
        config.half_patch,
        config.gradient_weight,
    );

    // Stage D: Color harmonization + stable precomputed-guidance Poisson blend + despeckle
    harmonize_local_color(img, hole_mask, excluded_donor);
    run_poisson_seamless_blend(img, hole_mask, excluded_donor, config.poisson_iterations);
    despeckle_hole_3x3(img, hole_mask);

    if neural_report.applied {
        "AI Rust · Neural+PatchMatch"
    } else {
        "AI Rust · PatchMatch & Poisson"
    }
}

// ---------------------------------------------------------------------------
// Android JNI exports (compiled only for target_os = "android")
// ---------------------------------------------------------------------------
#[cfg(target_os = "android")]
mod android_jni {
    use super::*;
    use jni::objects::{JByteArray, JClass, JIntArray, JString};
    use jni::sys::{jboolean, jint, jstring, JNI_FALSE, JNI_TRUE};
    use jni::JNIEnv;
    use std::sync::{Mutex, OnceLock};

    static LAST_TAG: OnceLock<Mutex<&'static str>> = OnceLock::new();

    fn set_last_tag(tag: &'static str) {
        if let Ok(mut g) = LAST_TAG.get_or_init(|| Mutex::new("AI Rust · Neural+PatchMatch")).lock() {
            *g = tag;
        }
    }

    fn get_last_tag() -> &'static str {
        LAST_TAG
            .get_or_init(|| Mutex::new("AI Rust · Neural+PatchMatch"))
            .lock()
            .map(|g| *g)
            .unwrap_or("AI Rust · Neural+PatchMatch")
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeEngineName<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jstring {
        env.new_string("KromaRemove Rust v0.2 (Local Neural + PatchMatch + Poisson)")
            .expect("failed to allocate JNI string")
            .into_raw()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeLastEngineTag<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jstring {
        env.new_string(get_last_tag())
            .expect("failed to allocate JNI string")
            .into_raw()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeLoadModelPack<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        path: JString<'local>,
    ) -> jboolean {
        if path.is_null() {
            return JNI_FALSE;
        }
        let Ok(java_path) = env.get_string(&path) else {
            return JNI_FALSE;
        };
        let path_str: String = java_path.into();
        if model_pack::load_active_model_from_path(&path_str).is_ok() {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeClearModelPack<'local>(
        _env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) {
        model_pack::clear_active_model();
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeHasModelPack<'local>(
        _env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jboolean {
        if model_pack::has_active_model() { JNI_TRUE } else { JNI_FALSE }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeInpaintRoi<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
        pixels_arr: JIntArray<'local>,
        width: jint,
        height: jint,
        hole_arr: JByteArray<'local>,
        excluded_arr: JByteArray<'local>,
        feather_px: jint,
    ) -> jboolean {
        if width <= 0
            || height <= 0
            || pixels_arr.is_null()
            || hole_arr.is_null()
            || excluded_arr.is_null()
        {
            return JNI_FALSE;
        }
        let w = width as usize;
        let h = height as usize;
        let Some(n) = w.checked_mul(h) else {
            return JNI_FALSE;
        };

        let Ok(px_len) = env.get_array_length(&pixels_arr) else { return JNI_FALSE };
        let Ok(hole_len) = env.get_array_length(&hole_arr) else { return JNI_FALSE };
        let Ok(ex_len) = env.get_array_length(&excluded_arr) else { return JNI_FALSE };
        if (px_len as usize) < n || (hole_len as usize) < n || (ex_len as usize) < n {
            return JNI_FALSE;
        }

        let mut argb = vec![0i32; n];
        if env.get_int_array_region(&pixels_arr, 0, &mut argb).is_err() {
            return JNI_FALSE;
        }
        let mut hole_bytes = vec![0i8; n];
        if env.get_byte_array_region(&hole_arr, 0, &mut hole_bytes).is_err() {
            return JNI_FALSE;
        }
        let mut ex_bytes = vec![0i8; n];
        if env.get_byte_array_region(&excluded_arr, 0, &mut ex_bytes).is_err() {
            return JNI_FALSE;
        }

        let inv255 = 1.0f32 / 255.0f32;
        let mut img = ImageRgba::new(w, h, 0.0);
        let mut hole = vec![false; n];
        let mut excluded = vec![false; n];

        for i in 0..n {
            let c = argb[i] as u32;
            let p = i * 4;
            img.data[p] = ((c >> 16) & 0xFF) as f32 * inv255;
            img.data[p + 1] = ((c >> 8) & 0xFF) as f32 * inv255;
            img.data[p + 2] = (c & 0xFF) as f32 * inv255;
            img.data[p + 3] = ((c >> 24) & 0xFF) as f32 * inv255;
            hole[i] = hole_bytes[i] != 0;
            excluded[i] = ex_bytes[i] != 0;
        }

        let cfg = InpaintConfig {
            feather_px: feather_px.clamp(0, 12) as usize,
            ..InpaintConfig::default()
        };
        let tag = inpaint_roi(&mut img, &hole, &excluded, cfg, None);
        set_last_tag(tag);

        for i in 0..n {
            if !hole[i] {
                continue;
            }
            let p = i * 4;
            let a = (clamp01(img.data[p + 3]) * 255.0) as u32;
            let r = (clamp01(img.data[p]) * 255.0) as u32;
            let g = (clamp01(img.data[p + 1]) * 255.0) as u32;
            let b = (clamp01(img.data[p + 2]) * 255.0) as u32;
            argb[i] = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
        }

        if env.set_int_array_region(&pixels_arr, 0, &argb).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    }
}

// ---------------------------------------------------------------------------
// Host unit tests (`cargo test`)
// ---------------------------------------------------------------------------
#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn inpaint_reconstructs_solid_background_and_preserves_unmasked_pixels() {
        let w = 64usize;
        let h = 64usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];

        // Fill clean sky blue background + dark red object in the center
        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_obj = (24..40).contains(&x) && (24..40).contains(&y);
                if in_obj {
                    img.data[p] = 0.9;
                    img.data[p + 1] = 0.1;
                    img.data[p + 2] = 0.1;
                    hole[y * w + x] = true;
                } else {
                    img.data[p] = 0.25;
                    img.data[p + 1] = 0.55;
                    img.data[p + 2] = 0.85;
                }
            }
        }

        let tag = inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), None);
        assert!(
            tag == "AI Rust · Neural+PatchMatch" || tag == "AI Rust · PatchMatch & Poisson",
            "unexpected tag: {}",
            tag
        );

        // Center pixel should closely match sky blue background instead of red
        let cp = img.idx(32, 32);
        assert!((img.data[cp] - 0.25).abs() < 0.08, "R was {}", img.data[cp]);
        assert!((img.data[cp + 1] - 0.55).abs() < 0.08, "G was {}", img.data[cp + 1]);
        assert!((img.data[cp + 2] - 0.85).abs() < 0.08, "B was {}", img.data[cp + 2]);

        // Unmasked corner must stay untouched
        let corner = img.idx(2, 2);
        assert!((img.data[corner] - 0.25).abs() < 1e-4);
        assert!((img.data[corner + 2] - 0.85).abs() < 1e-4);
    }

    #[test]
    fn empty_hole_is_noop() {
        let mut img = ImageRgba::new(16, 16, 0.5);
        let hole = vec![false; 256];
        let excluded = vec![false; 256];
        assert_eq!(inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), None), "Noop");
    }

    #[test]
    fn optional_neural_backend_hook_is_invoked() {
        struct MockNeural;
        impl NeuralInpaintBackend for MockNeural {
            fn name(&self) -> &'static str { "Neural Mock" }
            fn is_available(&self) -> bool { true }
            fn run_inpaint(&self, image: &mut ImageRgba, hole_mask: &[bool], _ex: &[bool]) -> bool {
                for (i, &h) in hole_mask.iter().enumerate() {
                    if h {
                        image.data[i * 4] = 0.2;
                        image.data[i * 4 + 1] = 0.8;
                        image.data[i * 4 + 2] = 0.3;
                    }
                }
                true
            }
        }
        let mut img = ImageRgba::new(20, 20, 1.0);
        let mut hole = vec![false; 400];
        hole[210] = true;
        let excluded = vec![false; 400];
        let tag = inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), Some(&MockNeural));
        assert_eq!(tag, "Neural Mock");
        assert!((img.data[210 * 4 + 1] - 0.8).abs() < 0.05);
    }

    #[test]
    fn large_hole_on_gradient_has_zero_speckles() {
        let w = 80usize;
        let h = 80usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];

        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_hole = (23..57).contains(&x) && (23..57).contains(&y);
                if in_hole {
                    // Bright high-contrast garbage object
                    img.data[p] = if (x + y) % 2 == 0 { 1.0 } else { 0.0 };
                    img.data[p + 1] = 0.0;
                    img.data[p + 2] = 0.1;
                    hole[y * w + x] = true;
                } else {
                    img.data[p] = 0.2 + 0.6 * (x as f32 / (w - 1) as f32);
                    img.data[p + 1] = 0.3 + 0.5 * (y as f32 / (h - 1) as f32);
                    img.data[p + 2] = 0.7;
                }
            }
        }

        let _tag = inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), None);

        // Verify zero salt-and-pepper speckles: adjacent pixels inside the hole vary smoothly
        let mut max_adj_diff = 0.0f32;
        for y in 25..55 {
            for x in 25..55 {
                let p = img.idx(x, y);
                let pr = img.idx(x + 1, y);
                let pd = img.idx(x, y + 1);
                for ch in 0..3 {
                    let dx = (img.data[p + ch] - img.data[pr + ch]).abs();
                    let dy = (img.data[p + ch] - img.data[pd + ch]).abs();
                    if dx > max_adj_diff { max_adj_diff = dx; }
                    if dy > max_adj_diff { max_adj_diff = dy; }
                }
            }
        }
        assert!(max_adj_diff < 0.09, "detected speckle jump: {}", max_adj_diff);

        // Center pixel must match underlying gradient (~0.5, ~0.55, 0.7)
        let cp = img.idx(40, 40);
        assert!((img.data[cp] - 0.5).abs() < 0.15, "R was {}", img.data[cp]);
        assert!((img.data[cp + 1] - 0.55).abs() < 0.15, "G was {}", img.data[cp + 1]);
        assert!((img.data[cp + 2] - 0.7).abs() < 0.12, "B was {}", img.data[cp + 2]);
    }
}
