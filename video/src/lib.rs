mod artwork;
mod phone;
mod scenes;
mod soundtrack;
mod timing;

use fframes::{
    AudioMap, AudioTimestamp::Second, AudioTrack, Duration, FFramesContext, Frame, Scene, Scenes,
    Svgr, Video, svgr,
};

pub use artwork::TrailerMedia;
use scenes::{Browse, Intro, Outro, Read};
use timing::{COVER, END, FPS, REVEAL_FRAMES, seconds};

const WIDTH: usize = 1920;
const HEIGHT: usize = 1080;

#[derive(Default)]
pub struct Pocket300 {
    intro: Intro,
    browse: Browse,
    read: Read,
    outro: Outro,
}

impl Video for Pocket300 {
    const FPS: usize = FPS;
    const WIDTH: usize = WIDTH;
    const HEIGHT: usize = HEIGHT;

    fn duration(&self) -> Duration<'_> {
        Duration::Auto
    }

    fn audio(&self) -> AudioMap<'_> {
        AudioMap::from([
            AudioTrack::new(soundtrack::TRACK, Second(0.0)..Second(seconds(END)))
                .gain_db(10.2)
                .fade_out(0.65),
        ])
    }

    fn define_scenes(&self) -> Scenes<'_> {
        Scenes::from(vec![
            &self.intro as &dyn Scene,
            &self.browse,
            &self.read,
            &self.outro,
        ])
    }

    fn render_frame<'a>(&'a self, frame: Frame, ctx: &FFramesContext<'a, '_>) -> Svgr<'a> {
        let desk = (frame.global_index < COVER + REVEAL_FRAMES).then(|| artwork::desk(&frame, ctx));
        svgr!(
            <svg xmlns="http://www.w3.org/2000/svg" width={WIDTH} height={HEIGHT}>
                {desk}
                {ctx.render_scenes(&frame)}
            </svg>
        )
    }
}
