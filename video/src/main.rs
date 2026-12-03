use std::{error::Error, process::ExitCode};

use fframes::{EncoderOptions, RenderOptions, cli};
use fframes_skia_renderer::{SkiaPipelineConfig, cli::SkiaRenderers};
use pocket300_video::{Pocket300, TrailerMedia};

fn main() -> Result<ExitCode, Box<dyn Error>> {
    let video = Pocket300::default();
    let media = TrailerMedia::load()?;
    let provider = media.provider();

    Ok(cli::new(
        &video,
        RenderOptions {
            media: Some(&provider),
            video_encoder_options: EncoderOptions {
                preferred_encoder: Some("libx264"),
                codec_params: Some(&[("crf", "18"), ("preset", "medium"), ("tune", "animation")]),
                ..Default::default()
            },
            ..Default::default()
        },
    )
    .renderers(SkiaRenderers::gpu(SkiaPipelineConfig::default()))
    .preview(fframes_native_player::cli_preview)
    .run())
}
