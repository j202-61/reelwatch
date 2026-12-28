#![no_std]
#![no_main]

use core::ptr::addr_of_mut;
use cmf_wp2_app::{Api, BUTTON, MESSAGE, PAUSE, RESUME};
use reelwatch_protocol::{parse, row_spans, Message as StreamMessage};

cmf_wp2_app::entry!(main);

#[repr(align(2))]
struct Aligned([u8; 128]);

// FMC host messages are <= 128 bytes. Alignment lets us read RGB565 as u16 safely.
static mut RX: Aligned = Aligned([0; 128]);

fn centre(api: &Api, text: &str) -> i16 {
    (api.width as i16 / 2) - (text.len() as i16 * 8)
}

fn status(api: &Api, text: &str, colour: u16) {
    api.rect(0, 0, api.width, api.height, 0x0000);
    api.text(centre(api, text), api.height as i16 / 2 - 8, text, colour);
    api.show();
}

fn main(api: &'static Api) -> i32 {
    let mut image: Option<(u16, u16)> = None;
    status(api, "ReelWatch", 0xFFFF);

    loop {
        let Some(event) = api.event(u32::MAX) else { continue };
        match event.kind {
            BUTTON => return 0,
            PAUSE => {
                // A stream interrupted by a system popup is not resumed mid-frame.
                image = None;
                loop {
                    match api.event(u32::MAX) {
                        Some(e) if e.kind == RESUME => break,
                        Some(e) if e.kind == BUTTON => return 0,
                        _ => {}
                    }
                }
                status(api, "waiting for phone", 0x8410);
            }
            RESUME => {
                image = None;
                status(api, "waiting for phone", 0x8410);
            }
            MESSAGE => {
                let buffer = unsafe { &mut *addr_of_mut!(RX.0) };
                // Publish once per drained batch, not once per DATA packet.
                let mut pixels_changed = false;
                // The FMC inbox is only four messages deep: always drain it fully.
                while let Some(bytes) = api.recv(buffer) {
                    match parse(bytes) {
                        Some(StreamMessage::Start { width, height }) => {
                            // Reject dimensions that cannot fit this loader's framebuffer.
                            if width > api.width || height > api.height {
                                image = None;
                                status(api, "image too large", 0xF800);
                                pixels_changed = false;
                                continue;
                            }
                            image = Some((width, height));
                            api.rect(0, 0, api.width, api.height, 0x0000);
                            api.text(centre(api, "receiving"), api.height as i16 - 48, "receiving", 0x07FF);
                            api.show();
                            pixels_changed = false;
                        }
                        Some(StreamMessage::Data { offset, pixels }) => {
                            let Some((width, height)) = image else { continue };
                            // Payload begins at byte 6; RX is 2-aligned, so RGB565 words are aligned.
                            let words = unsafe {
                                core::slice::from_raw_parts(pixels.as_ptr() as *const u16, pixels.len() / 2)
                            };
                            let origin_x = (api.width - width) / 2;
                            let origin_y = (api.height - height) / 2;
                            for (x, y, count, source) in row_spans(
                                offset,
                                pixels.len(),
                                width as usize,
                                height as usize,
                            ) {
                                api.pixels(
                                    &words[source..source + count],
                                    (origin_x + x as u16) as i16,
                                    (origin_y + y as u16) as i16,
                                    count as u16,
                                    1,
                                );
                            }
                            pixels_changed = true;
                        }
                        Some(StreamMessage::Done) => {
                            let Some((_, height)) = image else { continue };
                            // Place the label below the image only if it remains inside the round display.
                            let bottom = (api.height - height) / 2 + height;
                            if bottom <= api.height.saturating_sub(40) {
                                api.text(centre(api, "ready"), api.height as i16 - 32, "ready", 0x07E0);
                                api.show();
                                pixels_changed = false;
                            }
                        }
                        None => {}
                    }
                }
                if pixels_changed {
                    api.show();
                }
            }
            _ => {}
        }
    }
}
