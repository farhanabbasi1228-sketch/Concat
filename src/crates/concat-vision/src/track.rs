// SPDX-License-Identifier: AGPL-3.0-or-later
//! Follows a polygon through a clip with the pyramidal Lucas-Kanade flow the
//! stabilizer already uses. Points are source fractions 0..1.

use concat_core::frame::Frame;

use crate::MASK_RATE;
use crate::stabilize::track::{Gray, Pyramid};

/// The longest side a frame is read at for tracking.
const TRACK_SIDE: usize = 480;

/// Follows `polygon` through `frames` (one frame per mask instant, decoded at
/// `MASK_RATE`). Returns the tick (source ms) of each frame and the polygon at
/// that tick. A vertex the flow loses stays at its last known position.
pub fn track_polygon(
    frames: &mut dyn Iterator<Item = Frame>,
    polygon: &[(f32, f32)],
    from_ms: u64,
) -> (Vec<u64>, Vec<Vec<(f32, f32)>>) {
    let step = 1000 / u64::from(MASK_RATE);
    let mut ticks = Vec::new();
    let mut polys: Vec<Vec<(f32, f32)>> = Vec::new();
    let mut pts: Vec<(f32, f32)> = polygon.to_vec();
    let mut prev: Option<Pyramid> = None;
    let mut i: u64 = 0;

    for frame in frames {
        let mut gray = Gray::of_frame(&frame);
        while gray.width.max(gray.height) > TRACK_SIDE {
            gray = gray.half();
        }
        let w = gray.width as f32;
        let h = gray.height as f32;
        let pyr = Pyramid::of(gray);

        if let Some(prev) = &prev {
            for p in pts.iter_mut() {
                let from = (p.0 * w, p.1 * h);
                if let Some((nx, ny)) = prev.flow(&pyr, from) {
                    p.0 = (nx / w).clamp(0.0, 1.0);
                    p.1 = (ny / h).clamp(0.0, 1.0);
                }
            }
        }
        ticks.push(from_ms + i * step);
        polys.push(pts.clone());
        prev = Some(pyr);
        i += 1;
    }
    (ticks, polys)
}
