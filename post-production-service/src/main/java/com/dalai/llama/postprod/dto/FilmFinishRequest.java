package com.dalai.llama.postprod.dto;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionMotion;
import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.FilmTransition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * How to finish the film being joined. Every field is optional: an empty body joins with straight
 * cuts and no captions, exactly as before.
 *
 * @param captionStyle the look of every line that does not choose its own
 * @param captionFont  the face of every line that does not choose its own; null = each look's own
 * @param captionMotion how every run of caption words enters the frame; null = each look's own
 * @param captions     lines to burn in. A line placed by {@code shotNumber} runs across that shot; one
 *                     placed by seconds runs where it says. A line with neither is ignored. Spoken
 *                     dialogue lines are captioned from their sound layers, not listed here.
 */
public record FilmFinishRequest(
        FilmTransition transition,
        @DecimalMin("0.2") @DecimalMax("1.5") Double transitionSeconds,
        CaptionStyle captionStyle,
        CaptionFont captionFont,
        @Valid @Size(max = 200) List<CaptionLine> captions,
        CaptionMotion captionMotion,
        /** A name for this version of the film ("Invitation"); optional. */
        @Size(max = 80) String versionName
) {

    public FilmFinishRequest(FilmTransition transition, Double transitionSeconds, CaptionStyle captionStyle,
                             CaptionFont captionFont, List<CaptionLine> captions, CaptionMotion captionMotion) {
        this(transition, transitionSeconds, captionStyle, captionFont, captions, captionMotion, null);
    }

    public FilmFinishRequest(FilmTransition transition, Double transitionSeconds, CaptionStyle captionStyle,
                             CaptionFont captionFont, List<CaptionLine> captions) {
        this(transition, transitionSeconds, captionStyle, captionFont, captions, null);
    }

    public FilmFinishRequest(FilmTransition transition, Double transitionSeconds, CaptionStyle captionStyle,
                             List<CaptionLine> captions) {
        this(transition, transitionSeconds, captionStyle, null, captions);
    }

    /** @param style the line's own look, else the film's; @param font its own face, else the film's;
     *  @param position where on the picture it sits, else where its look puts it;
     *  @param size how big against its look's own size, else the look's own;
     *  @param colour its words' colour as #RRGGBB, else the look's own */
    public record CaptionLine(
            @NotBlank @Size(max = 300) String text,
            Integer shotNumber,
            @DecimalMin("0") Double startSeconds,
            @DecimalMin("0") Double endSeconds,
            CaptionStyle style,
            CaptionFont font,
            com.dalai.llama.postprod.domain.CaptionPosition position,
            com.dalai.llama.postprod.domain.CaptionSize size,
            @jakarta.validation.constraints.Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String colour
    ) {

        public CaptionLine(String text, Integer shotNumber, Double startSeconds, Double endSeconds,
                           CaptionStyle style, CaptionFont font, com.dalai.llama.postprod.domain.CaptionPosition position,
                           com.dalai.llama.postprod.domain.CaptionSize size) {
            this(text, shotNumber, startSeconds, endSeconds, style, font, position, size, null);
        }

        public CaptionLine(String text, Integer shotNumber, Double startSeconds, Double endSeconds,
                           CaptionStyle style, CaptionFont font, com.dalai.llama.postprod.domain.CaptionPosition position) {
            this(text, shotNumber, startSeconds, endSeconds, style, font, position, null, null);
        }

        public CaptionLine(String text, Integer shotNumber, Double startSeconds, Double endSeconds,
                           CaptionStyle style, CaptionFont font) {
            this(text, shotNumber, startSeconds, endSeconds, style, font, null);
        }

        public CaptionLine(String text, Integer shotNumber, Double startSeconds, Double endSeconds) {
            this(text, shotNumber, startSeconds, endSeconds, null, null);
        }
    }
}
