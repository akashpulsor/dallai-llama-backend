package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionMotion;
import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.dto.FilmFinishRequest;
import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * How one film is finished: the transition at its joins and its captions.
 *
 * <p>Read from the request when the film is asked for and stored on the row, then read back from
 * the row by the worker -- so the queue event stays an id and nothing else. Spoken dialogue's
 * captions are not stored here: the worker adds them from the sound layers ({@link #withCaptions}),
 * so they follow the dialogue as it is moved or reworded.
 */
public record FilmFinish(FilmTransition transition, double transitionSeconds,
                         CaptionStyle captionStyle, CaptionFont captionFont, CaptionMotion captionMotion,
                         List<CaptionLine> captions) {

    public static final double DEFAULT_TRANSITION_SECONDS = 0.4;

    public static final FilmFinish PLAIN = new FilmFinish(FilmTransition.CUT, 0, CaptionStyle.NONE, null, CaptionMotion.LOOK, List.of());

    public static FilmFinish of(FilmFinishRequest request) {
        if (request == null) {
            return PLAIN;
        }
        FilmTransition transition = request.transition() == null ? FilmTransition.CUT : request.transition();
        double seconds = request.transitionSeconds() == null ? DEFAULT_TRANSITION_SECONDS : request.transitionSeconds();
        CaptionStyle style = request.captionStyle() == null ? CaptionStyle.NONE : request.captionStyle();
        List<CaptionLine> lines = request.captions() == null ? List.of() : List.copyOf(request.captions());
        CaptionMotion motion = request.captionMotion() == null ? CaptionMotion.LOOK : request.captionMotion();
        return new FilmFinish(transition, transition.blends() ? seconds : 0, style, request.captionFont(), motion, lines);
    }

    public static FilmFinish of(FilmRender render) {
        FilmTransition transition = render.getTransition() == null ? FilmTransition.CUT : render.getTransition();
        double seconds = render.getTransitionSeconds() == null ? 0 : render.getTransitionSeconds().doubleValue();
        CaptionStyle style = render.getCaptionStyle() == null ? CaptionStyle.NONE : render.getCaptionStyle();
        CaptionMotion motion = render.getCaptionMotion() == null ? CaptionMotion.LOOK : render.getCaptionMotion();
        return new FilmFinish(transition, seconds, style, render.getCaptionFont(), motion, CaptionLinesCodec.read(render.getCaptions()));
    }

    /** Writes this onto a film that has not been joined yet. A plain finish leaves every column null. */
    public void applyTo(FilmRender render) {
        render.setTransition(transition.blends() ? transition : null);
        render.setTransitionSeconds(transition.blends() ? BigDecimal.valueOf(transitionSeconds) : null);
        render.setCaptionStyle(captionStyle == CaptionStyle.NONE ? null : captionStyle);
        render.setCaptionFont(captionFont);
        render.setCaptionMotion(captionMotion == CaptionMotion.LOOK ? null : captionMotion);
        render.setCaptions(hasCaptions() ? CaptionLinesCodec.write(captions) : null);
    }

    /** This finish with more lines, e.g. the captions of the film's spoken dialogue. */
    public FilmFinish withCaptions(List<CaptionLine> more) {
        if (more.isEmpty()) {
            return this;
        }
        List<CaptionLine> all = new ArrayList<>(captions);
        all.addAll(more);
        return new FilmFinish(transition, transitionSeconds, captionStyle, captionFont, captionMotion, List.copyOf(all));
    }

    /** Some line will be shown: it has a look of its own, or the film has one. */
    public boolean hasCaptions() {
        return captions.stream().anyMatch(line -> lookOf(line) != CaptionStyle.NONE);
    }

    /** Nothing to do after the join: the joined film is the finished film. */
    public boolean isPlain() {
        return !transition.blends() && !hasCaptions();
    }

    private CaptionStyle lookOf(CaptionLine line) {
        return line.style() != null ? line.style() : captionStyle;
    }
}
