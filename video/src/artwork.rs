use std::error::Error;

use fframes::{
    AudioData, CombinedMediaProvider, DynamicMediaProvider, FFramesContext, Frame,
    StaticMediaProvider, Svgr, media::ImageData, svgr,
};

use crate::{
    phone, soundtrack,
    timing::{BOARD, COVER, READER, REVEAL, THREAD, cue},
};

fframes::include_media_dir!(struct Typography, "media");

pub const FONT: &str = "Noto Sans SC";
pub const INK: &str = "#2c211b";
pub const ACCENT: &str = "#824a32";
pub const SECONDARY: &str = "#5f4c40";

pub struct TrailerMedia {
    fonts: Typography,
    artwork: DynamicMediaProvider<'static>,
}

impl TrailerMedia {
    pub fn load() -> Result<Self, Box<dyn Error>> {
        let fonts = Typography::prepare()?;
        let mut artwork = DynamicMediaProvider::default()
            .with_audio(soundtrack::TRACK, AudioData::Preloaded(soundtrack::music()));
        for (name, bytes) in [
            (
                "forum",
                include_bytes!("../../imgs/Pocket_preview.png").as_slice(),
            ),
            (
                "board",
                include_bytes!("../../imgs/preview_board.png").as_slice(),
            ),
            (
                "thread",
                include_bytes!("../../imgs/preview_thread.png").as_slice(),
            ),
            (
                "reader",
                include_bytes!("../../imgs/preview_reader.png").as_slice(),
            ),
            (
                "settings",
                include_bytes!("../../imgs/preview_reader_settings.png").as_slice(),
            ),
            (
                "icon",
                include_bytes!("../../app/src/main/res/mipmap-xxxhdpi/ic_launcher.png").as_slice(),
            ),
        ] {
            let image = ImageData::new_from_bytes(name, bytes)
                .map_err(|error| format!("Could not load {name}: {error:?}"))?;
            artwork = artwork.with_image(name, image);
        }
        Ok(Self { fonts, artwork })
    }

    pub fn provider(&self) -> CombinedMediaProvider<'_, 2> {
        CombinedMediaProvider::from([&self.fonts as &dyn fframes::MediaProvider, &self.artwork])
    }
}

pub fn app_icon<'a>(ctx: &FFramesContext<'a, '_>, x: i32, y: i32, size: i32) -> Svgr<'a> {
    ctx.get_image("icon").map_or_else(
        Svgr::empty,
        |icon| svgr!(<image x={x} y={y} width={size} height={size} href={icon.href()} />),
    )
}

pub fn desk<'a>(frame: &Frame, ctx: &FFramesContext<'a, '_>) -> Svgr<'a> {
    let exit = cue(frame, COVER, &REVEAL);
    let turn = cue(frame, READER, &REVEAL);
    let drift = 8.0 * (frame.seconds() * 0.81).sin() + 10.0 * turn;
    svgr!(
        <g>
            <defs>
                <linearGradient id="paper-light" x1="0%" y1="0%" x2="100%" y2="72%">
                    <stop stop-color="#fbf6ed" />
                    <stop offset="1" stop-color="#eddfcc" />
                </linearGradient>
                <linearGradient id="page-stack" x1="0%" y1="0%" x2="100%" y2="100%">
                    <stop stop-color="#f2e1ca" />
                    <stop offset="1" stop-color="#d6b99b" />
                </linearGradient>
            </defs>
            <rect width="1920" height="1080" fill="url(#paper-light)" />
            <g transform={format!("translate({} {})", 1050.0 + drift + 76.0 * exit, 69.0 - drift)}>
                <rect width="700" height="942" rx="58" fill="url(#page-stack)" />
                <rect x="12" y="12" width="676" height="918" rx="47"
                    fill="none" stroke="#fbf0de" stroke-opacity="0.78" stroke-width="1.5" />
                <path d="M637 0v118l-25-13-25 13V0" fill="#a46b4c" opacity="0.85" />
                <path d="M27 90v759m11-734v710M662 142v707m11-727v715"
                    fill="none" stroke="#9e7858" stroke-opacity="0.31" stroke-width="1.5" />
                {phone::render(frame, ctx)}
            </g>
            {reading_path(frame)}
        </g>
    )
}

fn reading_path(frame: &Frame) -> Svgr<'static> {
    let browse = cue(frame, BOARD, &REVEAL);
    let thread = cue(frame, THREAD, &REVEAL);
    let read = cue(frame, READER, &REVEAL);
    let x = 164.0 + 192.0 * thread + 192.0 * read;
    svgr!(
        <g>
            <path d="M164 829h384" stroke="#c8ad91" stroke-width="2" />
            <path d={format!("M164 829H{x}")} stroke={ACCENT} stroke-width="2" />
            <circle cx="164" cy="829" r="4.5" fill={ACCENT} />
            <circle cx="356" cy="829" r="4.5" fill={ACCENT} opacity={0.28 + 0.72 * thread} />
            <circle cx="548" cy="829" r="4.5" fill={ACCENT} opacity={0.28 + 0.72 * read} />
            <circle cx={x} cy="829" r="8.5" fill="#f9efe2" stroke={ACCENT} stroke-width="2.4" />
            <g font-family={FONT} font-size="30" font-weight="500" fill={SECONDARY}>
                <text x="158" y="887">"论坛"</text>
                <text x="350" y="887" opacity={0.68 + thread * 0.32}>"主题"</text>
                <text x="542" y="887" opacity={0.68 + read * 0.32}>"阅读"</text>
            </g>
            <path d="M151 804h26" stroke={ACCENT} stroke-width="2" opacity={1.0 - browse} />
        </g>
    )
}
