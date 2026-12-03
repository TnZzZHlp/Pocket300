use std::{borrow::Cow, f32::consts::TAU};

use fframes::media::PreloadedAudioData;

use crate::timing::{BOARD, END, OUTRO, READER, SETTINGS, THREAD, seconds};

pub const TRACK: &str = "Pocket score";
const RATE: u32 = 48_000;
const BEAT_SECONDS: f32 = 0.55;

pub fn music() -> PreloadedAudioData<'static> {
    let frames = (seconds(END) * RATE as f32).round() as usize;
    let mut mix = Mix {
        left: vec![0.0; frames],
        right: vec![0.0; frames],
    };

    for (at, chord) in [
        (0.0, [48, 55, 59, 64]),
        (seconds(BOARD), [45, 52, 60, 67]),
        (seconds(THREAD), [41, 48, 57, 64]),
        (seconds(READER), [43, 50, 57, 64]),
        (seconds(SETTINGS), [41, 48, 57, 60]),
        (seconds(OUTRO), [48, 55, 59, 64]),
    ] {
        for (index, note) in chord.into_iter().enumerate() {
            let pan = [-0.14, 0.28, -0.36, 0.14][index];
            mix.add_note(at, 2.9, note, 0.065, pan, Tone::Pad);
        }
    }

    for (beat, key, gain, pan) in [
        (0.0, 67, 0.15, -0.26),
        (1.0, 72, 0.15, 0.16),
        (2.5, 76, 0.13, 0.30),
        (4.0, 71, 0.15, -0.18),
        (5.0, 67, 0.16, -0.24),
        (6.0, 69, 0.20, 0.04),
        (7.0, 72, 0.15, 0.26),
        (8.5, 76, 0.15, -0.26),
        (10.0, 77, 0.19, 0.18),
        (11.0, 72, 0.14, -0.30),
        (12.5, 69, 0.17, -0.12),
        (14.0, 67, 0.20, 0.04),
        (15.5, 71, 0.15, 0.27),
        (17.0, 76, 0.16, -0.14),
        (19.0, 72, 0.17, 0.30),
        (20.0, 69, 0.15, 0.08),
        (21.5, 65, 0.16, -0.21),
        (23.0, 67, 0.14, -0.22),
        (24.0, 72, 0.20, 0.06),
        (25.0, 76, 0.14, 0.24),
        (26.5, 67, 0.14, -0.30),
        (28.0, 72, 0.17, 0.05),
        (28.15, 76, 0.10, 0.28),
    ] {
        let at = beat * BEAT_SECONDS;
        mix.add_note(at, 1.8, key, gain, pan, Tone::Tine);
        mix.add_note(at + 0.205, 1.2, key, gain * 0.20, -pan, Tone::Tine);
    }

    for (at, key) in [(BOARD, 48), (THREAD, 53), (READER, 43), (OUTRO, 48)] {
        mix.add_note(seconds(at), 0.72, key, 0.13, 0.0, Tone::Tine);
    }

    PreloadedAudioData {
        samples: Cow::Owned(mix.left),
        right: Some(Cow::Owned(mix.right)),
        sample_rate: RATE,
    }
}

#[derive(Clone, Copy)]
enum Tone {
    Pad,
    Tine,
}

struct Mix {
    left: Vec<f32>,
    right: Vec<f32>,
}

impl Mix {
    fn add_note(&mut self, at: f32, length: f32, note: u8, gain: f32, pan: f32, tone: Tone) {
        let first = (at * RATE as f32).round() as usize;
        let count = ((length * RATE as f32) as usize).min(self.left.len().saturating_sub(first));
        let pitch = TAU * 440.0 * 2.0_f32.powf((f32::from(note) - 69.0) / 12.0);
        let angle = (pan + 1.0) * TAU / 8.0;
        let (right_gain, left_gain) = angle.sin_cos();

        for index in 0..count {
            let t = index as f32 / RATE as f32;
            let phase = t * pitch;
            let tail = ((length - t) / 0.35).clamp(0.0, 1.0);
            let voice = match tone {
                Tone::Pad => {
                    let swell = (t / 0.28).min(1.0);
                    (phase.sin() + 0.15 * (phase * 2.007).sin()) * swell * tail * (-t * 0.83).exp()
                }
                Tone::Tine => {
                    let attack = (t / 0.009).min(1.0);
                    let overtones = 0.31 * (phase * 2.0).sin() * (-t * 7.0).exp()
                        + 0.13 * (phase * 3.006).sin() * (-t * 14.0).exp();
                    (phase.sin() + overtones) * attack * tail * (-t * 3.5).exp()
                }
            } * gain;
            self.left[first + index] += voice * left_gain;
            self.right[first + index] += voice * right_gain;
        }
    }
}
