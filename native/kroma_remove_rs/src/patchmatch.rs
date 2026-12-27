//! Multi-scale PatchMatch completion with patch voting, plus a harmonic fill for
//! smooth or very thin regions.
//!
//! Only pixels inside the hole are ever written. Excluded pixels are never copied
//! into the hole, but they still count when patches are compared, so an ink line
//! running along an excluded gutter can be continued.

use crate::{splitmix32, ImageRgba};

const HALF: isize = 3;
const PM_SWEEPS: usize = 4;

/// Which reconstruction method [`fill`] selected.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Method {
    /// Gradient-preserving interpolation (flat areas, gradients, hairline holes).
    Smooth,
    /// Exemplar-based texture and structure synthesis.
    PatchMatch,
}

#[derive(Clone)]
struct Level {
    w: usize,
    h: usize,
    px: Vec<[f32; 4]>,
    hole: Vec<bool>,
    /// Pixels that must not be copied from (excluded or transparent).
    blocked: Vec<bool>,
    /// Transparent pixels, which carry no usable color at all.
    empty: Vec<bool>,
}

impl Level {
    fn known(&self, i: usize) -> bool {
        !self.hole[i] && !self.blocked[i]
    }

    fn neighbors(&self, i: usize) -> impl Iterator<Item = usize> + '_ {
        let (x, y, w) = (i % self.w, i / self.w, self.w);
        [
            (x > 0).then(|| i - 1),
            (x + 1 < w).then(|| i + 1),
            (y > 0).then(|| i - w),
            (y + 1 < self.h).then(|| i + w),
        ]
        .into_iter()
        .flatten()
    }

    /// 4-connected distance of each hole pixel from the hole border (border = 1).
    fn depth(&self) -> Vec<u32> {
        let mut depth = vec![0u32; self.hole.len()];
        let mut queue: std::collections::VecDeque<usize> =
            (0..self.hole.len()).filter(|&i| !self.hole[i]).collect();
        while let Some(i) = queue.pop_front() {
            for n in self.neighbors(i) {
                if self.hole[n] && depth[n] == 0 {
                    depth[n] = depth[i] + 1;
                    queue.push_back(n);
                }
            }
        }
        depth
    }

    /// Box-filtered half-resolution copy. A coarse pixel is a hole if any child is,
    /// so removed-object colors never leak into coarse levels.
    fn half(&self) -> Level {
        let (w, h) = (self.w.div_ceil(2), self.h.div_ceil(2));
        let mut out = Level {
            w,
            h,
            px: vec![[0.0; 4]; w * h],
            hole: vec![false; w * h],
            blocked: vec![false; w * h],
            empty: vec![false; w * h],
        };
        for y in 0..h {
            for x in 0..w {
                let o = y * w + x;
                let mut sum = [0.0f32; 4];
                let mut count = 0.0;
                let mut context = [0.0f32; 4];
                let mut context_count = 0.0;
                for yy in y * 2..(y * 2 + 2).min(self.h) {
                    for xx in x * 2..(x * 2 + 2).min(self.w) {
                        let i = yy * self.w + xx;
                        out.hole[o] |= self.hole[i];
                        out.blocked[o] |= self.blocked[i];
                        out.empty[o] |= self.empty[i];
                        if !self.hole[i] && !self.empty[i] {
                            for c in 0..4 {
                                context[c] += self.px[i][c];
                            }
                            context_count += 1.0;
                        }
                        if self.known(i) {
                            for c in 0..4 {
                                sum[c] += self.px[i][c];
                            }
                            count += 1.0;
                        }
                    }
                }
                if count > 0.0 {
                    out.px[o] = sum.map(|v| v / count);
                } else if context_count > 0.0 {
                    out.px[o] = context.map(|v| v / context_count);
                }
            }
        }
        out
    }
}

/// Solves Laplace's equation inside the hole for the residual around a fitted
/// color plane, so linear gradients continue exactly.
fn harmonic_fill(level: &mut Level, plane: &[[f32; 3]; 4]) {
    let w = level.w;
    let model = |i: usize, c: usize| {
        plane[c][0] + plane[c][1] * (i % w) as f32 + plane[c][2] * (i / w) as f32
    };
    let holes: Vec<usize> = (0..level.hole.len()).filter(|&i| level.hole[i]).collect();
    let mut residual = vec![[0.0f32; 4]; level.px.len()];
    for i in 0..level.px.len() {
        if level.known(i) {
            for c in 0..4 {
                residual[i][c] = level.px[i][c] - model(i, c);
            }
        }
    }
    // Over-relaxation factor suited to the hole's size.
    let span = (holes.len() as f32).sqrt().max(2.0);
    let omega = (2.0 / (1.0 + std::f32::consts::PI / span)).clamp(1.0, 1.95);
    for _ in 0..600 {
        let mut change = 0.0f32;
        for &i in &holes {
            let mut sum = [0.0f32; 4];
            let mut count = 0.0;
            for n in level.neighbors(i) {
                if level.hole[n] || level.known(n) {
                    for c in 0..4 {
                        sum[c] += residual[n][c];
                    }
                    count += 1.0;
                }
            }
            if count == 0.0 {
                continue;
            }
            for c in 0..4 {
                let delta = omega * (sum[c] / count - residual[i][c]);
                residual[i][c] += delta;
                change = change.max(delta.abs());
            }
        }
        if change < 2e-4 {
            break;
        }
    }
    for &i in &holes {
        for c in 0..4 {
            level.px[i][c] = (model(i, c) + residual[i][c]).clamp(0.0, 1.0);
        }
    }
}

/// Least-squares color plane over the ring around the hole, and its RMS error.
fn fit_ring(level: &Level) -> Option<([[f32; 3]; 4], f32)> {
    let mut ring = vec![false; level.hole.len()];
    let mut front: Vec<usize> = (0..level.hole.len()).filter(|&i| level.hole[i]).collect();
    let mut seen = level.hole.clone();
    for _ in 0..6 {
        let mut next = Vec::new();
        for &i in &front {
            for n in level.neighbors(i) {
                if !seen[n] {
                    seen[n] = true;
                    ring[n] = level.known(n);
                    next.push(n);
                }
            }
        }
        front = next;
    }
    let ids: Vec<usize> = (0..ring.len()).filter(|&i| ring[i]).collect();
    if ids.is_empty() {
        return None;
    }
    let n = ids.len() as f64;
    let pos = |i: usize| ((i % level.w) as f64, (i / level.w) as f64);
    let (mx, my) = ids.iter().fold((0.0, 0.0), |a, &i| {
        (a.0 + pos(i).0 / n, a.1 + pos(i).1 / n)
    });
    let (mut sxx, mut syy, mut sxy) = (1e-6, 1e-6, 0.0);
    for &i in &ids {
        let (dx, dy) = (pos(i).0 - mx, pos(i).1 - my);
        sxx += dx * dx;
        syy += dy * dy;
        sxy += dx * dy;
    }
    let det = sxx * syy - sxy * sxy;
    let mut plane = [[0.0f32; 3]; 4];
    let mut error = 0.0f64;
    for c in 0..4 {
        let mean: f64 = ids.iter().map(|&i| level.px[i][c] as f64).sum::<f64>() / n;
        let (mut sxv, mut syv) = (0.0, 0.0);
        for &i in &ids {
            let dv = level.px[i][c] as f64 - mean;
            sxv += (pos(i).0 - mx) * dv;
            syv += (pos(i).1 - my) * dv;
        }
        let (bx, by) = if det.abs() > 1e-9 {
            ((sxv * syy - syv * sxy) / det, (syv * sxx - sxv * sxy) / det)
        } else {
            (0.0, 0.0)
        };
        plane[c] = [(mean - bx * mx - by * my) as f32, bx as f32, by as f32];
        for &i in &ids {
            let e = level.px[i][c] as f64 - (mean + bx * (pos(i).0 - mx) + by * (pos(i).1 - my));
            error += e * e;
        }
    }
    Some((plane, (error / (n * 4.0)).sqrt() as f32))
}

struct Search<'a> {
    level: &'a Level,
    /// Centers whose whole patch is known.
    valid: &'a [bool],
    sources: &'a [usize],
    weight: &'a [f32],
}

impl Search<'_> {
    /// Weighted SSD between the patches at `t` and `s`, abandoned once above `best`.
    fn distance(&self, t: usize, s: usize, best: f32) -> f32 {
        let (w, h) = (self.level.w as isize, self.level.h as isize);
        let (tx, ty) = (t as isize % w, t as isize / w);
        let mut sum = 0.0;
        let mut total = 0.0;
        // The full weight of this target patch, needed for early termination.
        for dy in -HALF..=HALF {
            for dx in -HALF..=HALF {
                let (x, y) = (tx + dx, ty + dy);
                if x >= 0 && y >= 0 && x < w && y < h {
                    total += self.weight[(y * w + x) as usize];
                }
            }
        }
        let limit = best * total;
        for dy in -HALF..=HALF {
            for dx in -HALF..=HALF {
                let (x, y) = (tx + dx, ty + dy);
                if x < 0 || y < 0 || x >= w || y >= h {
                    continue;
                }
                let ti = (y * w + x) as usize;
                let si = (s as isize + dy * w + dx) as usize;
                let (a, b) = (self.level.px[ti], self.level.px[si]);
                let mut d = 0.0;
                for c in 0..4 {
                    d += (a[c] - b[c]) * (a[c] - b[c]);
                }
                sum += d * self.weight[ti];
            }
            if sum >= limit {
                return f32::MAX;
            }
        }
        sum / total.max(1e-6)
    }

    fn random_source(&self, rng: &mut u32) -> usize {
        self.sources[splitmix32(rng) as usize % self.sources.len()]
    }

    fn improve(&self, t: usize, s: usize, nnf: &mut [usize], dist: &mut [f32]) {
        if s != nnf[t] && self.valid[s] {
            let d = self.distance(t, s, dist[t]);
            if d < dist[t] {
                dist[t] = d;
                nnf[t] = s;
            }
        }
    }

    fn run(&self, targets: &[usize], nnf: &mut [usize], dist: &mut [f32], rng: &mut u32) {
        let (w, h) = (self.level.w as isize, self.level.h as isize);
        for &t in targets {
            if !self.valid[nnf[t]] {
                nnf[t] = self.random_source(rng);
            }
            dist[t] = self.distance(t, nnf[t], f32::MAX);
        }
        for sweep in 0..PM_SWEEPS {
            let step: isize = if sweep % 2 == 0 { 1 } else { -1 };
            for k in 0..targets.len() {
                let t = targets[if step == 1 { k } else { targets.len() - 1 - k }];
                let (tx, ty) = (t as isize % w, t as isize / w);
                // Propagation: shift the neighbor's match by the same offset.
                for (dx, dy) in [(step, 0), (0, step)] {
                    let (nx, ny) = (tx - dx, ty - dy);
                    if nx < 0 || ny < 0 || nx >= w || ny >= h {
                        continue;
                    }
                    let source = nnf[(ny * w + nx) as usize];
                    if source == usize::MAX {
                        continue;
                    }
                    let (sx, sy) = (source as isize % w + dx, source as isize / w + dy);
                    if sx >= 0 && sy >= 0 && sx < w && sy < h {
                        self.improve(t, (sy * w + sx) as usize, nnf, dist);
                    }
                }
                // Random search in shrinking windows around the current best.
                let mut radius = w.max(h);
                while radius >= 1 {
                    let (bx, by) = (nnf[t] as isize % w, nnf[t] as isize / w);
                    let span = (radius * 2 + 1) as u32;
                    let sx = bx + (splitmix32(rng) % span) as isize - radius;
                    let sy = by + (splitmix32(rng) % span) as isize - radius;
                    if sx >= 0 && sy >= 0 && sx < w && sy < h {
                        self.improve(t, (sy * w + sx) as usize, nnf, dist);
                    }
                    radius /= 2;
                }
            }
        }
    }
}

/// Every hole pixel takes a weighted vote from all patches that cover it.
/// A small `sharpness` lets the best matches dominate, which keeps detail crisp.
fn vote(level: &mut Level, targets: &[usize], nnf: &[usize], dist: &[f32], sharpness: f32) {
    let (w, h) = (level.w as isize, level.h as isize);
    let mut ranked: Vec<f32> = targets.iter().map(|&t| dist[t]).collect();
    ranked.sort_by(f32::total_cmp);
    let sigma = (ranked[ranked.len() / 4] * sharpness).max(1e-5);
    let mut acc = vec![[0.0f32; 4]; level.px.len()];
    let mut norm = vec![0.0f32; level.px.len()];
    for &t in targets {
        let weight = (-dist[t] / sigma).exp().max(1e-12);
        let (tx, ty) = (t as isize % w, t as isize / w);
        for dy in -HALF..=HALF {
            for dx in -HALF..=HALF {
                let (x, y) = (tx + dx, ty + dy);
                if x < 0 || y < 0 || x >= w || y >= h {
                    continue;
                }
                let i = (y * w + x) as usize;
                if !level.hole[i] {
                    continue;
                }
                let source = (nnf[t] as isize + dy * w + dx) as usize;
                if level.blocked[source] {
                    continue;
                }
                let s = level.px[source];
                for c in 0..4 {
                    acc[i][c] += s[c] * weight;
                }
                norm[i] += weight;
            }
        }
    }
    for i in 0..level.px.len() {
        if level.hole[i] && norm[i] > 0.0 {
            level.px[i] = acc[i].map(|v| v / norm[i]);
        }
    }
}

/// Source centers that may be copied and whose patch holds real image content.
fn valid_sources(level: &Level) -> Vec<bool> {
    let (w, h) = (level.w, level.h);
    let r = HALF as usize;
    let mut valid = vec![false; w * h];
    for y in r..h.saturating_sub(r) {
        for x in r..w.saturating_sub(r) {
            valid[y * w + x] = level.known(y * w + x)
                && (y - r..=y + r).all(|yy| {
                    (x - r..=x + r).all(|xx| {
                        let i = yy * w + xx;
                        !level.hole[i] && !level.empty[i]
                    })
                });
        }
    }
    valid
}

/// Runs coarse-to-fine completion. Returns `false` when there is no usable source patch.
fn synthesize(base: &Level) -> Option<Level> {
    let mut pyramid = vec![base.clone()];
    loop {
        let top = &pyramid[pyramid.len() - 1];
        let thickness = top.depth().into_iter().max().unwrap_or(0);
        if thickness <= HALF as u32 || top.w.min(top.h) < 32 {
            break;
        }
        let next = top.half();
        if !valid_sources(&next).contains(&true) {
            break;
        }
        pyramid.push(next);
    }

    let mut rng = 0x5EED_1234u32;
    let mut coarser: Option<(usize, usize, Vec<usize>)> = None;
    for li in (0..pyramid.len()).rev() {
        let level = &mut pyramid[li];
        let (w, h) = (level.w, level.h);
        let valid = valid_sources(level);
        let sources: Vec<usize> = (0..w * h).filter(|&i| valid[i]).collect();
        if sources.is_empty() {
            return None;
        }
        // Targets are all patches that overlap the hole.
        let targets: Vec<usize> = (0..w * h)
            .filter(|&i| {
                let (x, y) = (i % w, i / w);
                let r = HALF as usize;
                (y.saturating_sub(r)..=(y + r).min(h - 1)).any(|yy| {
                    (x.saturating_sub(r)..=(x + r).min(w - 1)).any(|xx| level.hole[yy * w + xx])
                })
            })
            .collect();
        // Known pixels are trusted most; guesses deep inside the hole least.
        let weight: Vec<f32> = level
            .depth()
            .into_iter()
            .enumerate()
            .map(|(i, d)| {
                if level.hole[i] {
                    1.3f32.powi(-(d.min(30) as i32))
                } else if level.empty[i] {
                    0.0
                } else {
                    1.0
                }
            })
            .collect();

        let mut nnf = vec![usize::MAX; w * h];
        let mut dist = vec![f32::MAX; w * h];
        for &t in &targets {
            nnf[t] = match &coarser {
                Some((cw, ch, cnnf)) => {
                    let (x, y) = (t % w, t / w);
                    let c = cnnf[(y / 2).min(ch - 1) * cw + (x / 2).min(cw - 1)];
                    if c == usize::MAX {
                        sources[splitmix32(&mut rng) as usize % sources.len()]
                    } else {
                        let sx = ((c % cw) * 2 + x % 2).min(w - 1);
                        let sy = ((c / cw) * 2 + y % 2).min(h - 1);
                        sy * w + sx
                    }
                }
                None => sources[splitmix32(&mut rng) as usize % sources.len()],
            };
        }

        if coarser.is_none() {
            let mean = fit_ring(level).map_or([[0.5, 0.0, 0.0]; 4], |(p, _)| p);
            harmonic_fill(level, &mean);
        } else {
            // Initialize this level from the upsampled matches.
            for &t in &targets {
                if !valid[nnf[t]] {
                    nnf[t] = sources[splitmix32(&mut rng) as usize % sources.len()];
                }
                dist[t] = 0.0;
            }
            vote(level, &targets, &nnf, &dist, 1.0);
        }

        let iterations = match li {
            0 => 3,
            1 => 4,
            _ => 8,
        };
        for it in 0..iterations {
            let search = Search {
                level,
                valid: &valid,
                sources: &sources,
                weight: &weight,
            };
            search.run(&targets, &mut nnf, &mut dist, &mut rng);
            let sharpness = if li == 0 && it + 1 == iterations { 0.1 } else { 0.5 };
            vote(level, &targets, &nnf, &dist, sharpness);
        }
        coarser = Some((w, h, nnf));
    }
    Some(pyramid.swap_remove(0))
}

/// Fills `hole` pixels of `img` in place. Returns `None` if nothing surrounds the hole.
pub fn fill(img: &mut ImageRgba, hole: &[bool], excluded: &[bool]) -> Option<Method> {
    let (w, h) = (img.width, img.height);
    let empty: Vec<bool> = (0..w * h)
        .map(|i| !hole[i] && img.data[i * 4 + 3] <= 0.05)
        .collect();
    let mut level = Level {
        w,
        h,
        px: img
            .data
            .chunks_exact(4)
            .map(|p| [p[0], p[1], p[2], p[3]])
            .collect(),
        hole: hole.to_vec(),
        blocked: (0..w * h)
            .map(|i| empty[i] || (!hole[i] && excluded[i]))
            .collect(),
        empty,
    };
    let (plane, error) = fit_ring(&level)?;
    let thickness = level.depth().into_iter().max().unwrap_or(0);

    let mut method = Method::Smooth;
    if error < 0.015 || thickness <= 1 {
        harmonic_fill(&mut level, &plane);
    } else if let Some(filled) = synthesize(&level) {
        level = filled;
        method = Method::PatchMatch;
    } else {
        harmonic_fill(&mut level, &plane);
    }

    for i in (0..w * h).filter(|&i| hole[i]) {
        img.data[i * 4..i * 4 + 4].copy_from_slice(&level.px[i]);
    }
    Some(method)
}

#[cfg(test)]
mod tests {
    use super::*;

    const N: usize = 96;

    /// Paints `scene`, covers a square with a red object, fills it, and returns
    /// the mean absolute RGB error inside the hole.
    fn error(scene: impl Fn(usize, usize) -> f32) -> (f32, Method) {
        let mut img = ImageRgba::new(N, N, 1.0);
        let mut hole = vec![false; N * N];
        for y in 0..N {
            for x in 0..N {
                let inside = (34..62).contains(&x) && (34..62).contains(&y);
                hole[y * N + x] = inside;
                for c in 0..3 {
                    let v = if inside { [1.0, 0.0, 0.0][c] } else { scene(x, y) };
                    img.data[(y * N + x) * 4 + c] = v;
                }
            }
        }
        let before = img.data.clone();
        let method = fill(&mut img, &hole, &vec![false; N * N]).unwrap();
        let mut sum = 0.0;
        let mut count = 0.0;
        for i in 0..N * N {
            if hole[i] {
                for c in 0..3 {
                    sum += (img.data[i * 4 + c] - scene(i % N, i / N)).abs();
                    count += 1.0;
                }
            } else {
                assert_eq!(img.data[i * 4..i * 4 + 4], before[i * 4..i * 4 + 4]);
            }
        }
        (sum / count, method)
    }

    #[test]
    fn gradient_continues_smoothly() {
        let (e, m) = error(|x, y| 0.1 + 0.004 * x as f32 + 0.003 * y as f32);
        assert_eq!(m, Method::Smooth);
        assert!(e < 0.01, "error {e}");
    }

    #[test]
    fn repeating_stripes_stay_sharp() {
        let (e, m) = error(|x, _| if x % 8 < 4 { 0.1 } else { 0.9 });
        assert_eq!(m, Method::PatchMatch);
        assert!(e < 0.08, "error {e}");
    }

    #[test]
    fn screentone_dots_are_rebuilt() {
        let (e, _) = error(|x, y| if x % 6 < 2 && y % 6 < 2 { 0.0 } else { 1.0 });
        assert!(e < 0.1, "error {e}");
    }

    #[test]
    fn line_art_stays_connected() {
        let (e, _) = error(|_, y| if (46..50).contains(&y) { 0.0 } else { 1.0 });
        assert!(e < 0.05, "error {e}");
    }

    #[test]
    fn border_along_excluded_gutter_is_continued() {
        // Dark art above a slanted ink border and a white, excluded gutter.
        let edge = |x: usize| 70 - x / 4;
        let scene = |x: usize, y: usize| {
            if y >= edge(x) {
                1.0
            } else if y + 4 >= edge(x) {
                0.0
            } else {
                0.35
            }
        };
        let mut img = ImageRgba::new(N, N, 1.0);
        let mut hole = vec![false; N * N];
        let mut excluded = vec![false; N * N];
        for i in 0..N * N {
            let (x, y) = (i % N, i / N);
            hole[i] = (30..66).contains(&x) && y < edge(x) && y + 24 >= edge(x);
            excluded[i] = y >= edge(x);
            let v = if hole[i] { 0.8 } else { scene(x, y) };
            img.data[i * 4..i * 4 + 3].fill(v);
        }
        fill(&mut img, &hole, &excluded).unwrap();
        let border: Vec<usize> = (0..N * N)
            .filter(|&i| hole[i] && (i / N) + 3 >= edge(i % N))
            .collect();
        let dark = border.iter().filter(|&&i| img.data[i * 4] < 0.2).count();
        assert!(dark * 10 >= border.len() * 8, "{dark} of {}", border.len());
    }

    #[test]
    fn excluded_pixels_are_never_sampled() {
        let mut img = ImageRgba::new(N, N, 1.0);
        let mut hole = vec![false; N * N];
        let mut excluded = vec![false; N * N];
        for i in 0..N * N {
            let (x, y) = (i % N, i / N);
            hole[i] = (40..56).contains(&x) && (40..56).contains(&y);
            excluded[i] = x < 30;
            let v = if excluded[i] { 0.0 } else if (x / 3 + y / 3) % 2 == 0 { 0.6 } else { 0.9 };
            img.data[i * 4..i * 4 + 3].fill(v);
        }
        fill(&mut img, &hole, &excluded).unwrap();
        assert!((0..N * N).filter(|&i| hole[i]).all(|i| img.data[i * 4] > 0.45));
    }

    #[test]
    fn degenerate_inputs_do_not_panic() {
        for (w, h) in [(1, 1), (3, 40), (40, 3), (9, 9)] {
            let mut img = ImageRgba::new(w, h, 0.5);
            let mut hole = vec![false; w * h];
            hole[w * h / 2] = true;
            fill(&mut img, &hole, &vec![false; w * h]);
            assert!(img.data.iter().all(|v| v.is_finite()));
        }
        let mut img = ImageRgba::new(8, 8, 0.5);
        assert!(fill(&mut img, &[true; 64], &[false; 64]).is_none());
    }
}
