package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionMotion;
import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.dto.FilmFinishRequest;
import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FilmFinishTest {

    @Test
    void noBodyIsAPlainJoinAndLeavesEveryColumnNull() {
        FilmRender render = new FilmRender();
        FilmFinish.of((FilmFinishRequest) null).applyTo(render);

        assertThat(render.getTransition()).isNull();
        assertThat(render.getCaptionStyle()).isNull();
        assertThat(render.getCaptions()).isNull();
        assertThat(FilmFinish.of(render).isPlain()).isTrue();
    }

    @Test
    void whatWasAskedForSurvivesTheRowTheWorkerReads() {
        FilmFinishRequest request = new FilmFinishRequest(FilmTransition.CROSSFADE, 0.5, CaptionStyle.REEL,
                List.of(new CaptionLine("Saat phere", 4, null, null)));
        FilmRender render = new FilmRender();
        FilmFinish.of(request).applyTo(render);

        FilmFinish read = FilmFinish.of(render);
        assertThat(read.transition()).isEqualTo(FilmTransition.CROSSFADE);
        assertThat(read.transitionSeconds()).isEqualTo(0.5);
        assertThat(read.captionStyle()).isEqualTo(CaptionStyle.REEL);
        assertThat(read.captions()).containsExactly(new CaptionLine("Saat phere", 4, null, null));
    }

    @Test
    void aCrossfadeWithNoLengthGetsTheDefaultAndCaptionsWithNoStyleAreNotKept() {
        FilmFinish finish = FilmFinish.of(new FilmFinishRequest(FilmTransition.DIP_TO_BLACK, null, null,
                List.of(new CaptionLine("x", 1, null, null))));

        assertThat(finish.transitionSeconds()).isEqualTo(FilmFinish.DEFAULT_TRANSITION_SECONDS);
        assertThat(finish.hasCaptions()).isFalse();
        assertThat(finish.isPlain()).isFalse();
    }

    @Test
    void aLineWithItsOwnLookIsShownEvenWhenTheFilmHasNoneAndTheFontSurvivesTheRow() {
        FilmFinishRequest request = new FilmFinishRequest(null, null, null, CaptionFont.CINZEL_DECORATIVE,
                List.of(new CaptionLine("Shubh Vivah", 1, null, null, CaptionStyle.ELEGANT, null)));
        FilmRender render = new FilmRender();
        FilmFinish.of(request).applyTo(render);

        FilmFinish read = FilmFinish.of(render);
        assertThat(read.hasCaptions()).isTrue();
        assertThat(read.captionFont()).isEqualTo(CaptionFont.CINZEL_DECORATIVE);
        assertThat(read.captions().get(0).style()).isEqualTo(CaptionStyle.ELEGANT);
    }

    @Test
    void dialogueCaptionsAreAddedAtRenderTimeAndMakeAPlainFilmCaptioned() {
        FilmFinish plain = FilmFinish.PLAIN.withCaptions(List.of());
        FilmFinish spoken = FilmFinish.PLAIN.withCaptions(
                List.of(new CaptionLine("Namaste", null, 1.0, 2.0, CaptionStyle.KARAOKE, null)));

        assertThat(plain.isPlain()).isTrue();
        assertThat(spoken.isPlain()).isFalse();
        assertThat(spoken.captions()).hasSize(1);
    }

    @Test
    void theChosenCaptionMotionSurvivesTheRowAndTheLooksOwnIsStoredAsNothing() {
        FilmRender render = new FilmRender();
        FilmFinish.of(new FilmFinishRequest(null, null, CaptionStyle.REEL, null,
                List.of(new CaptionLine("Shubh Vivah", 1, null, null)), CaptionMotion.SLIDE_UP)).applyTo(render);
        assertThat(FilmFinish.of(render).captionMotion()).isEqualTo(CaptionMotion.SLIDE_UP);

        FilmRender plain = new FilmRender();
        FilmFinish.of(new FilmFinishRequest(null, null, CaptionStyle.REEL, List.of())).applyTo(plain);
        assertThat(plain.getCaptionMotion()).isNull();
        assertThat(FilmFinish.of(plain).captionMotion()).isEqualTo(CaptionMotion.LOOK);
    }
}
