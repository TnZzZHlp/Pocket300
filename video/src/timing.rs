use std::sync::LazyLock;

use fframes::{
    AnimateRuntimeInput, Frame,
    animation::{AnimationRuntime, Easing},
};

pub const FPS: usize = 30;
pub const BOARD: usize = 99;
pub const THREAD: usize = 165;
pub const READER: usize = 231;
pub const SETTINGS: usize = 313;
pub const CLOSE_SETTINGS: usize = 381;
pub const OUTRO: usize = 396;
pub const HANDOFF: usize = 10;
pub const COVER: usize = OUTRO - HANDOFF;
pub const END: usize = 528;
pub const REVEAL_FRAMES: usize = 16;

pub const fn seconds(frames: usize) -> f32 {
    frames as f32 / FPS as f32
}

pub static REVEAL: LazyLock<AnimationRuntime> =
    LazyLock::new(|| AnimationRuntime::new(seconds(REVEAL_FRAMES), &Easing::EaseInOut));
pub static RISE: LazyLock<AnimationRuntime> =
    LazyLock::new(|| AnimationRuntime::new(seconds(17), &Easing::EaseOut));
pub static FADE: LazyLock<AnimationRuntime> =
    LazyLock::new(|| AnimationRuntime::new(seconds(9), &Easing::EaseOut));

pub fn cue(frame: &Frame, at: usize, motion: &AnimationRuntime) -> f32 {
    if frame.global_index <= at {
        return 0.0;
    }

    let local_start = at as f32 - (frame.global_index - frame.index) as f32;
    frame.animate_runtime(AnimateRuntimeInput {
        on_second: local_start / FPS as f32,
        from: 0.0,
        to: 1.0,
        animation_runtime: motion,
    })
}
