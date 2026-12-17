package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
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

    /** The script, or empty when no line has a look to be shown in. */
    public Optional<String> write(List<TimedCaption> captions, CaptionStyle filmStyle, CaptionFont filmFont,
                                  int width, int height) {
        Map<StyleKey, String> styleNames = new LinkedHashMap<>();
        StringBuilder events = new StringBuilder();
        for (TimedCaption caption : captions) {
            CaptionLook look = looks.get(caption.style() != null ? caption.style() : filmStyle);
            if (look == null) {
                continue;
            }
            CaptionFont chosen = caption.font() != null ? caption.font() : filmFont != null ? filmFont : look.defaultFont();
            CaptionFont font = chosen.forText(caption.text());
            String name = styleNames.computeIfAbsent(new StyleKey(look, font), key -> "C" + styleNames.size());
            look.appendEvents(events, caption, font, name);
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
                ass.append(key.look().assStyle(width, height).line(name, key.font())).append('\n'));
        return Optional.of(ass.append("\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
                .append(events).toString());
    }

    private record StyleKey(CaptionLook look, CaptionFont font) {
    }
}
