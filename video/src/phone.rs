use std::sync::LazyLock;

use fframes::{
    FFramesContext, Frame, Svgr,
    animation::{AnimationRuntime, Easing},
    svgr,
};

use crate::timing::{BOARD, CLOSE_SETTINGS, FADE, READER, REVEAL, SETTINGS, THREAD, cue, seconds};

const SCREEN_WIDTH: f32 = 414.0;
const SCREEN_HEIGHT: f32 = 864.8;
const SHEET_TOP: f32 = 423.2;

static SHEET: LazyLock<AnimationRuntime> =
    LazyLock::new(|| AnimationRuntime::new(seconds(19), &Easing::EaseInOut));

pub fn render<'a>(frame: &Frame, ctx: &FFramesContext<'a, '_>) -> Svgr<'a> {
    svgr!(
        <g transform="translate(143 38)">
            <defs>
                <clipPath id="screen-window" clipPathUnits="userSpaceOnUse">
                    <rect width={SCREEN_WIDTH} height={SCREEN_HEIGHT} rx="32" />
                </clipPath>
                <clipPath id="sheet-crop" clipPathUnits="userSpaceOnUse">
                    <rect y={SHEET_TOP} width={SCREEN_WIDTH} height={SCREEN_HEIGHT - SHEET_TOP} />
                </clipPath>
            </defs>
            <rect x="-15" y="-5" width="460" height="895" rx="47" fill="#432d1d" opacity="0.11" />
            <rect x="-16" y="-13" width="446" height="891" rx="45" fill="#33261f" />
            <rect x="-14" y="-11" width="442" height="887" rx="43" fill="none"
                stroke="#99765c" stroke-opacity="0.7" stroke-width="1.5" />
            <g clip-path="url(#screen-window)">
                <rect width={SCREEN_WIDTH} height={SCREEN_HEIGHT} fill="#f8f6f0" />
                {screen(frame, ctx)}
            </g>
        </g>
    )
}

fn screenshot<'a>(ctx: &FFramesContext<'a, '_>, name: &str) -> Svgr<'a> {
    ctx.get_image(name).map_or_else(
        Svgr::empty,
        |image| svgr!(<image width={SCREEN_WIDTH} height={SCREEN_HEIGHT} href={image.href()} />),
    )
}

fn screen<'a>(frame: &Frame, ctx: &FFramesContext<'a, '_>) -> Svgr<'a> {
    let (at, from, to) = match frame.global_index {
        i if i < BOARD => return screenshot(ctx, "forum"),
        i if i < THREAD => (BOARD, "forum", "board"),
        i if i < READER => (THREAD, "board", "thread"),
        _ => (READER, "thread", "reader"),
    };
    let move_in = cue(frame, at, &REVEAL);
    let incoming = if to == "reader" {
        reader(frame, ctx)
    } else {
        screenshot(ctx, to)
    };
    let target = if to == "board" {
        target_ring(frame, THREAD - 14, 207, 568, true)
    } else {
        Svgr::empty()
    };

    if move_in >= 1.0 {
        return svgr!(<g>{incoming}{target}</g>);
    }

    svgr!(
        <g>
            <g transform={format!("translate({} 0)", -56.0 * move_in)}>
                {screenshot(ctx, from)}
                <rect width={SCREEN_WIDTH} height={SCREEN_HEIGHT} fill="#281c14"
                    opacity={0.14 * move_in} />
            </g>
            <g transform={format!("translate({} 0)", SCREEN_WIDTH * (1.0 - move_in))}>
                <rect x="-5" width="5" height={SCREEN_HEIGHT} fill="#31251c" opacity="0.13" />
                {incoming}
                {target}
            </g>
        </g>
    )
}

fn reader<'a>(frame: &Frame, ctx: &FFramesContext<'a, '_>) -> Svgr<'a> {
    let panel = cue(frame, SETTINGS, &SHEET) * (1.0 - cue(frame, CLOSE_SETTINGS, &REVEAL));
    let dy = (SCREEN_HEIGHT - SHEET_TOP) * (1.0 - panel);
    svgr!(
        <g>
            {screenshot(ctx, "reader")}
            {target_ring(frame, SETTINGS - 15, 384, 27, false)}
            <rect width={SCREEN_WIDTH} height={SCREEN_HEIGHT} fill="#000" opacity={0.32 * panel} />
            <g transform={format!("translate(0 {dy})")}>
                <g clip-path="url(#sheet-crop)">
                    {screenshot(ctx, "settings")}
                </g>
            </g>
        </g>
    )
}

fn target_ring(frame: &Frame, start: usize, x: i32, y: i32, row: bool) -> Svgr<'static> {
    let arrive = cue(frame, start, &FADE);
    let vanish = cue(frame, start + 8, &FADE);
    let opacity = arrive * (1.0 - vanish);
    if row {
        svgr!(
            <rect x={x - 196} y={y - 44} width="392" height="99" rx="16"
                fill="none" stroke="#a8633d" stroke-width="3" opacity={opacity} />
        )
    } else {
        svgr!(
            <circle cx={x} cy={y} r={14.0 + 7.0 * arrive} fill="none"
                stroke="#a8633d" stroke-width="2.5" opacity={opacity} />
        )
    }
}
