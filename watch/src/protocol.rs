//! ReelWatch phone-to-watch RGB565 stream protocol.
//! Compatible with FMC's temporary bitmap-stream format (docs/bitmap-assets.md).

#![no_std]

pub const MAGIC: u8 = 0xB5;
pub const START: u8 = 1;
pub const DATA: u8 = 2;
pub const DONE: u8 = 3;
pub const MAX_SIDE: u16 = 466;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Message<'a> {
    Start { width: u16, height: u16 },
    Data { offset: u32, pixels: &'a [u8] },
    Done,
}

/// Parse one untrusted FMC host message. Invalid lengths, dimensions and alignment are rejected.
pub fn parse(bytes: &[u8]) -> Option<Message<'_>> {
    match bytes {
        [MAGIC, START, w0, w1, h0, h1] => {
            let width = u16::from_le_bytes([*w0, *w1]);
            let height = u16::from_le_bytes([*h0, *h1]);
            ((1..=MAX_SIDE).contains(&width) && (1..=MAX_SIDE).contains(&height))
                .then_some(Message::Start { width, height })
        }
        [MAGIC, DATA, o0, o1, o2, o3, pixels @ ..]
            if !pixels.is_empty()
                && pixels.len() % 2 == 0
                && u32::from_le_bytes([*o0, *o1, *o2, *o3]) % 2 == 0 =>
        {
            Some(Message::Data {
                offset: u32::from_le_bytes([*o0, *o1, *o2, *o3]),
                pixels,
            })
        }
        [MAGIC, DONE] => Some(Message::Done),
        _ => None,
    }
}

/// Iterate over row spans touched by a chunk: (x, y, pixel_count, source_pixel_index).
/// Chunks past the end are ignored and chunks crossing rows are split safely.
pub fn row_spans(offset: u32, byte_len: usize, width: usize, height: usize) -> RowSpans {
    let first = offset as usize / 2;
    let total = width.saturating_mul(height);
    let remaining = if width == 0 || first >= total {
        0
    } else {
        (byte_len / 2).min(total - first)
    };
    RowSpans {
        at: first,
        remaining,
        source: 0,
        width,
        height,
    }
}

pub struct RowSpans {
    at: usize,
    remaining: usize,
    source: usize,
    width: usize,
    height: usize,
}

impl Iterator for RowSpans {
    type Item = (usize, usize, usize, usize);

    fn next(&mut self) -> Option<Self::Item> {
        if self.remaining == 0 || self.width == 0 {
            return None;
        }
        let x = self.at % self.width;
        let y = self.at / self.width;
        if y >= self.height {
            return None;
        }
        let count = self.remaining.min(self.width - x);
        let source = self.source;
        self.at += count;
        self.remaining -= count;
        self.source += count;
        Some((x, y, count, source))
    }
}

#[cfg(test)]
mod tests {
    extern crate std;
    use super::*;
    use std::vec::Vec;

    #[test]
    fn parses_valid_and_rejects_malformed_messages() {
        assert_eq!(parse(&[0xB5, 1, 64, 0, 32, 0]), Some(Message::Start { width: 64, height: 32 }));
        assert_eq!(parse(&[0xB5, 1, 211, 1, 1, 0]), None);
        assert_eq!(parse(&[0xB5, 3]), Some(Message::Done));
        assert_eq!(parse(&[0xB5, 3, 0]), None);
        assert_eq!(parse(&[0xB5, 2, 1, 0, 0, 0, 7, 0]), None);
        assert_eq!(parse(&[0xB5, 2, 0, 0, 0, 0, 7]), None);
    }

    fn collect(offset: u32, len: usize, width: usize, height: usize) -> Vec<(usize, usize, usize, usize)> {
        row_spans(offset, len, width, height).collect()
    }

    #[test]
    fn chunks_are_split_at_row_boundaries_and_clipped() {
        assert_eq!(collect(0, 8, 4, 3), [(0, 0, 4, 0)]);
        assert_eq!(collect(2, 6, 4, 3), [(1, 0, 3, 0)]);
        assert_eq!(collect(6, 12, 4, 3), [(3, 0, 1, 0), (0, 1, 4, 1), (0, 2, 1, 5)]);
        assert_eq!(collect(20, 16, 4, 3), [(2, 2, 2, 0)]);
        assert_eq!(collect(48, 8, 4, 3), []);
    }
}
