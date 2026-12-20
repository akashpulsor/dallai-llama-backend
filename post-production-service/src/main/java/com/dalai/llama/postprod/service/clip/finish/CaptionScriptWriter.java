package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionMotion;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Writes the one ASS script a film's captions are burned in from, whatever mix of looks and faces
 * its lines use: every (look, face) pair in use gets its own style line, and each line's events are
 * written by its look.
 *
 * <p>A line's look is its own, else the film's; its face is its own, else the film's, else the
 * look's -- then moved to a Devanagari face if the words need one.
 */
@Component
public class CaptionScriptWriter {

    private final Map<CaptionStyle, CaptionLook> looks;

    public CaptionScriptWriter(List<CaptionLook> looks) {
        this.looks = looks.stream().collect(Collectors.toMap(CaptionLook::style, Function.identity()));
    }

    /** The script with each look's own entrance. */
    public Optional<String> write(List<TimedCaption> captions, CaptionStyle filmStyle, CaptionFont filmFont,
                                  int width, int height) {
        return write(captions, filmStyle, filmFont, CaptionMotion.LOOK, width, height);
    }

    /** The script, or empty when no line has a look to be shown in. Every run of words enters by
     * {@code motion}, drawn from where its own look anchors it. */
    public Optional<String> write(List<TimedCaption> captions, CaptionStyle filmStyle, CaptionFont filmFont,
                                  CaptionMotion motion, int width, int height) {
        Map<StyleKey, String> styleNames = new LinkedHashMap<>();
        StringBuilder events = new StringBuilder();
        for (TimedCaption caption : captions) {
            CaptionLook look = looks.get(caption.style() != null ? caption.style() : filmStyle);
            if (look == null) {
                continue;
            }
            CaptionFont chosen = caption.font() != null ? caption.font() : filmFont != null ? filmFont : look.defaultFont();
            CaptionFont font = chosen.forText(caption.text());
            Integer numpad = caption.position() == null ? null : caption.position().numpad();
            Double scale = caption.size() == null ? null : caption.size().scale();
            String colour = caption.colour();
            String name = styleNames.computeIfAbsent(new StyleKey(look, font, numpad, scale, colour), key -> "C" + styleNames.size());
            look.appendEvents(events, caption, font, name,
                    CaptionEntry.tags(motion, look.assStyle(width, height).placed(numpad, scale, colour, height), width, height));
        }
        if (events.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder ass = new StringBuilder()
                .append("[Script Info]\nScriptType: v4.00+\n")
                .append("PlayResX: ").append(width).append('\n')
                .append("PlayResY: ").append(height).append('\n')
                .append("WrapStyle: 0\nScaledBorderAndShadow: yes\n\n")
                .append("[V4+ Styles]\n").append(AssStyle.FORMAT).append('\n');
        styleNames.forEach((key, name) ->
                ass.append(key.look().assStyle(width, height).placed(key.numpad(), key.scale(), key.colour(), height).line(name, key.font())).append('\n'));
        return Optional.of(ass.append("\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
                .append(events).toString());
    }

    /** @param numpad the line's place and @param scale its size, null for the look's own -- lines
     *  placed, sized or coloured apart need styles apart */
    private record StyleKey(CaptionLook look, CaptionFont font, Integer numpad, Double scale, String colour) {
    }
}
