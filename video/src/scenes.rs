use fframes::{Duration, FFramesContext, Frame, Overlap, Scene, Svgr, svgr};

use crate::{
    artwork::{ACCENT, FONT, INK, SECONDARY, app_icon},
    timing::{
        BOARD, CLOSE_SETTINGS, COVER, END, FADE, HANDOFF, OUTRO, READER, REVEAL, RISE, SETTINGS,
        cue, seconds,
    },
};

const INTRO_EXIT: usize = BOARD - HANDOFF;
const BROWSE_EXIT: usize = READER - HANDOFF;

#[derive(Debug, Default)]
pub struct Intro;

impl Scene for Intro {
    fn duration(&self) -> Duration<'_> {
        Duration::Frames(BOARD)
    }

    fn render_frame<'a>(&'a self, frame: Frame, ctx: &FFramesContext<'a, '_>) -> Svgr<'a> {
        let end = cue(&frame, INTRO_EXIT, &FADE);
        let lead = cue(&frame, 4, &RISE);
        let mark = cue(&frame, 0, &RISE);
        svgr!(
            <g opacity={1.0 - end} transform={format!("translate({} 0)", -32.0 * end)}>
                <g transform={format!("translate(0 {})", -15.0 * (1.0 - mark))}>
                    {app_icon(ctx, 161, 241, 102)}
                </g>
                <text x="151" y="506" font-family={FONT} font-weight="700" font-size="152"
                    letter-spacing="-5" fill={INK}>"Pocket300"</text>
                <text x="163" y="618" font-family={FONT} font-weight="500" font-size="57"
                    fill={ACCENT} opacity={0.75 + 0.25 * lead}
                    transform={format!("translate(0 {})", 16.0 * (1.0 - lead))}>
                    "百合会，装进口袋"
                </text>
            </g>
        )
    }
}

#[derive(Debug, Default)]
pub struct Browse;

impl Scene for Browse {
    fn duration(&self) -> Duration<'_> {
        Duration::Frames(READER - BOARD)
    }

    fn overlap(&self) -> Overlap {
        Overlap::Previous(seconds(HANDOFF))
    }

    fn render_frame<'a>(&'a self, frame: Frame, _: &FFramesContext<'a, '_>) -> Svgr<'a> {
        let at = BOARD - 5;
        headline(
            &frame,
            at,
            BROWSE_EXIT,
            "逛逛板块",
            "点开想看的帖",
            Some("浏览主题 · 回复 · 投票"),
        )
    }
}

#[derive(Debug, Default)]
pub struct Read;

impl Scene for Read {
    fn duration(&self) -> Duration<'_> {
        Duration::Frames(OUTRO - READER)
    }

    fn overlap(&self) -> Overlap {
        Overlap::Previous(seconds(HANDOFF))
    }

    fn render_frame<'a>(&'a self, frame: Frame, _: &FFramesContext<'a, '_>) -> Svgr<'a> {
        let start = READER - 5;
        let sub = cue(&frame, start + 9, &RISE);
        let settings = cue(&frame, SETTINGS, &RISE) * (1.0 - cue(&frame, CLOSE_SETTINGS, &REVEAL));
        svgr!(
            <g>
                <defs>
                    <clipPath id="reader-description">
                        <rect x="158" y="611" width="760" height="58" />
                    </clipPath>
                </defs>
                {headline(&frame, start, COVER, "把楼里的故事", "读下去", None)}
                <g clip-path="url(#reader-description)" font-family={FONT} font-weight="500"
                    font-size="39" fill={SECONDARY} opacity={1.0 - cue(&frame, COVER, &FADE)}>
                    <g transform={format!("translate(0 {})", 18.0 * (1.0 - sub) - 58.0 * settings)}>
                        <text x="163" y="655" opacity={sub}>"文字阅读器 · 仅看楼主"</text>
                        <text x="163" y="713">"字号、字体、配色，随你调"</text>
                    </g>
                </g>
            </g>
        )
    }
}

fn headline(
    frame: &Frame,
    at: usize,
    exit: usize,
    line_one: &'static str,
    line_two: &'static str,
    description: Option<&'static str>,
) -> Svgr<'static> {
    let first = cue(frame, at, &RISE);
    let second = cue(frame, at + 3, &RISE);
    let end = cue(frame, exit, &FADE);
    let description = description.map(|description| {
        let sub = cue(frame, at + 8, &RISE);
        svgr!(
            <text x="163" y="655" font-family={FONT} font-weight="500" font-size="39"
                fill={SECONDARY} opacity={sub} transform={format!("translate(0 {})", 18.0 * (1.0 - sub))}>
                {description}
            </text>
        )
    });
    svgr!(
        <g opacity={1.0 - end} transform={format!("translate({} 0)", -30.0 * end)}>
            <g font-family={FONT} font-weight="700" letter-spacing="-2">
                <text x="156" y="429" font-size="106" fill={INK} opacity={first}
                    transform={format!("translate({} 0)", 32.0 * (1.0 - first))}>
                    {line_one}
                </text>
                <text x="156" y="555" font-size="106" fill={ACCENT} opacity={second}
                    transform={format!("translate({} 0)", 42.0 * (1.0 - second))}>
                    {line_two}
                </text>
            </g>
            {description}
        </g>
    )
}

#[derive(Debug, Default)]
pub struct Outro;

impl Scene for Outro {
    fn duration(&self) -> Duration<'_> {
        Duration::Frames(END - OUTRO)
    }

    fn overlap(&self) -> Overlap {
        Overlap::Previous(seconds(HANDOFF))
    }

    fn render_frame<'a>(&'a self, frame: Frame, ctx: &FFramesContext<'a, '_>) -> Svgr<'a> {
        let cover = cue(&frame, COVER, &REVEAL);
        let mark = cue(&frame, OUTRO, &RISE);
        let title = cue(&frame, OUTRO + 6, &RISE);
        let action = cue(&frame, OUTRO + 13, &RISE);
        svgr!(
            <g>
                <defs>
                    <radialGradient id="closing-paper" cx="50%" cy="27%" r="74%">
                        <stop stop-color="#51382b" />
                        <stop offset="1" stop-color="#241b18" />
                    </radialGradient>
                </defs>
                <rect width="1920" height="1080" fill="url(#closing-paper)" opacity={cover} />
                <g opacity={mark} transform={format!("translate(0 {})", 38.0 * (1.0 - mark))}>
                    {app_icon(ctx, 881, 203, 158)}
                </g>
                <g opacity={title} transform={format!("translate(0 {})", 23.0 * (1.0 - title))}
                    text-anchor="middle" font-family={FONT}>
                    <text x="960" y="527" font-size="139" font-weight="700" letter-spacing="-4"
                        fill="#fff2df">"Pocket300"</text>
                    <text x="960" y="626" font-size="39" font-weight="500" fill="#e9cdb3">
                        "第三方百合会 Android 客户端"
                    </text>
                </g>
                <g opacity={action} transform={format!("translate(0 {})", 18.0 * (1.0 - action))}
                    text-anchor="middle" font-family={FONT}>
                    <path d="M825 700h270" stroke="#af8266" stroke-width="1.5" />
                    <text x="960" y="777" font-size="41" font-weight="700" fill="#fff2df">
                        "在 GitHub 下载"
                    </text>
                    <text x="960" y="836" font-size="33" font-weight="500" fill="#e9cdb3">
                        "github.com/TnZzZHlp/Pocket300"
                    </text>
                </g>
            </g>
        )
    }
}
