package com.dalai.llama.videogen.service.generationplan;

import com.dalai.llama.videogen.dto.shotcontext.Camera;
import com.dalai.llama.videogen.dto.shotcontext.Character;
import com.dalai.llama.videogen.dto.shotcontext.Lighting;
import com.dalai.llama.videogen.dto.shotcontext.ShotContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A shot's video prompt written straight from its own fields, with no model call. The clip starts
 * from the shot's production frame, which already settles who is there, what they wear and where
 * they are; the prompt's job is what moves: the action, how each person plays it, the camera and
 * the light.
 *
 * <p>Prepare uses it when the AI writer is unavailable, so a film is never held up by it. Unlike
 * the raw composed prompt it leaves out what a video model cannot use -- lens and sensor specs,
 * crew blocking ("smartphone on an overhead tripod") and the film-wide continuity list.
 */
public final class FramePromptWriter {

    private FramePromptWriter() {
    }

    /** {@code speech} false: the clip is made silent and the line, if any, laid on afterwards. */
    public static String write(ShotContext shot, int seconds, boolean speech, int maxChars) {
        List<String> sentences = new ArrayList<>();
        String action = shot.narrative() == null ? null : shot.narrative().scriptLine();
        if (present(action)) sentences.add(sentence(action));
        for (Character person : shot.characters() == null ? List.<Character>of() : shot.characters()) {
            if (!present(person.name())) continue;
            if (present(person.performanceDirection())) {
                sentences.add(sentence(person.name().trim() + ": " + person.performanceDirection().replace(" | ", "; ")));
            }
            if (present(person.wardrobeNote())) {
                sentences.add(sentence(person.name().trim() + " wears " + person.wardrobeNote().trim() + ", as in the starting frame"));
            }
        }
        String camera = camera(shot.camera());
        if (camera != null) sentences.add(sentence("Camera: " + camera));
        String light = light(shot.lighting());
        if (light != null) sentences.add(sentence("Light: " + light));
        sentences.add("One continuous " + seconds + "-second shot that begins exactly on the starting frame: keep every face, outfit, "
                + "prop and the setting as they are, and move only what the action needs.");
        sentences.add(speech ? "No on-screen text or captions." : "No one speaks and no lips move. No on-screen text or captions.");
        return fit(sentences, maxChars);
    }

    private static String camera(Camera camera) {
        if (camera == null) return null;
        String size = camera.shotSize() == null ? null : switch (camera.shotSize()) {
            case EWS -> "extreme wide shot";
            case VWS -> "very wide shot";
            case WS -> "wide shot";
            case MWS -> "medium wide shot";
            case MS -> "medium shot";
            case MCU -> "medium close-up";
            case CU -> "close-up";
            case ECU -> "extreme close-up";
            case INSERT -> "insert shot";
            case OTS -> "over-the-shoulder shot";
        };
        String movement = Stream.of(camera.movementType(), camera.movementTrajectory(), camera.movementSpeed())
                .filter(FramePromptWriter::present).map(String::trim).distinct().collect(Collectors.joining(", "));
        String joined = Stream.of(size, movement.isEmpty() ? null : movement)
                .filter(FramePromptWriter::present).collect(Collectors.joining(", "));
        return joined.isEmpty() ? null : joined;
    }

    private static String light(Lighting lighting) {
        if (lighting == null) return null;
        String mood = lighting.mood() == null ? null : lighting.mood().name().toLowerCase(Locale.ROOT).replace('_', ' ') + " mood";
        String joined = Stream.of(lighting.keyLightNote(), mood).filter(FramePromptWriter::present)
                .map(s -> s.trim().replaceAll("\\.$", "")).collect(Collectors.joining(", "));
        return joined.isEmpty() ? null : joined;
    }

    /** Whole sentences, in order, while they fit with the closing instructions; the first one -- the
     * action -- always stays, and the closing instructions are dropped before it is. */
    private static String fit(List<String> sentences, int maxChars) {
        List<String> body = sentences.subList(0, sentences.size() - 2);
        List<String> closing = new ArrayList<>(sentences.subList(sentences.size() - 2, sentences.size()));
        List<String> kept = new ArrayList<>();
        for (String s : body) {
            String candidate = String.join(" ", join(kept, s, closing));
            if (candidate.length() > maxChars && !kept.isEmpty()) break;
            kept.add(s);
        }
        while (!closing.isEmpty() && String.join(" ", join(kept, null, closing)).length() > maxChars) {
            closing.remove(0);
        }
        String text = String.join(" ", join(kept, null, closing));
        return text.length() <= maxChars ? text : text.substring(0, maxChars);
    }

    private static List<String> join(List<String> kept, String next, List<String> closing) {
        List<String> all = new ArrayList<>(kept);
        if (next != null) all.add(next);
        all.addAll(closing);
        return all;
    }

    private static String sentence(String text) {
        String t = text.trim().replaceAll("[,;\\s]+$", "");
        return t.endsWith(".") || t.endsWith("!") || t.endsWith("?") ? t : t + ".";
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
