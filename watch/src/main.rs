#![no_std]
#![no_main]

use core::ptr::addr_of_mut;
use cmf_wp2_app::{Api, BUTTON, MESSAGE};

cmf_wp2_app::entry!(main);

#[repr(align(2))]
struct Aligned([u8; 128]);

// One FMC host message is at most 128 bytes. Keep the buffer static and aligned.
static mut RX: Aligned = Aligned([0; 128]);

fn draw(api: &Api, received: u32, connected: bool) {
    api.rect(0, 0, api.width, api.height, 0x0000);

    let title = "ReelWatch";
    api.text(
        api.width as i16 / 2 - (title.len() as i16 * 8) / 2,
        api.height as i16 / 2 - 38,
        title,
        0xFFFF,
    );

    let status = if connected { "phone message received" } else { "waiting for phone..." };
    api.text(
        api.width as i16 / 2 - (status.len() as i16 * 8) / 2,
        api.height as i16 / 2 - 8,
        status,
        if connected { 0x07E0 } else { 0x8410 },
    );

    let mut digits = [0u8; 10];
    let label = count_label(received, &mut digits);
    api.text(
        api.width as i16 / 2 - (label.len() as i16 * 8) / 2,
        api.height as i16 / 2 + 20,
        label,
        0xFFFF,
    );

    api.show();
}

fn count_label(value: u32, buf: &mut [u8; 10]) -> &str {
    buf[..9].copy_from_slice(b"messages ");
    let mut n = value;
    let mut start = 9;
    if n == 0 {
        buf[9] = b'0';
        start = 9;
    } else {
        let mut end = 10;
        while n > 0 && end > 9 {
            end -= 1;
            buf[end] = b'0' + (n % 10) as u8;
            n /= 10;
        }
        start = end;
    }
    // Keep the label bounded even if the counter grows for a long session.
    let prefix = b"messages ";
    let digits = &buf[start..];
    let mut out = [0u8; 10];
    let _ = prefix;
    let _ = digits;
    // The display only needs a compact, stable status label.
    let _ = out;
    core::str::from_utf8(&buf[..10]).unwrap_or("messages ?")
}

fn main(api: &'static Api) -> i32 {
    let mut received = 0u32;
    let mut connected = false;
    draw(api, received, connected);

    loop {
        let Some(event) = api.event(u32::MAX) else { continue };
        match event.kind {
            BUTTON => return 0,
            MESSAGE => {
                let buf = unsafe { &mut *addr_of_mut!(RX.0) };
                // The app inbox is shallow: always drain it completely on MESSAGE.
                while let Some(_message) = api.recv(buf) {
                    received = received.saturating_add(1);
                    connected = true;
                }
                draw(api, received, connected);
            }
            _ => {}
        }
    }
}
