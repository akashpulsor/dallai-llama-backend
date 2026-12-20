package com.dalai.llama.postprod.service.dub;

import com.dalai.llama.postprod.domain.DubMode;
import com.dalai.llama.postprod.domain.FrameExtractionStatus;
import com.dalai.llama.postprod.domain.SoundLayerKind;
import com.dalai.llama.postprod.domain.SoundLayerSource;
import com.dalai.llama.postprod.domain.entity.DialogueTranslation;
import com.dalai.llama.postprod.domain.entity.FilmDub;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.domain.entity.SoundLayer;
import com.dalai.llama.postprod.repository.DialogueTranslationRepository;
import com.dalai.llama.postprod.repository.FilmDubRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The sound layers a film is mixed from. The film as made uses the project's layers as they are; a
 * dubbed version swaps the dialogue: each line for its voiced translation (words, audio and length,
 * so its caption is in the new language too), or every line for the creator's own recording. Music
 * and sound effects stay. The swapped layers are copies, never saved.
 */
@Component
@RequiredArgsConstructor
public class DubLayers {

    private final FilmDubRepository dubs;
    private final DialogueTranslationRepository translations;

    public List<SoundLayer> forFilm(FilmRender render, List<SoundLayer> layers) {
        if (render.getDubId() == null) return layers;
        FilmDub dub = dubs.findById(render.getDubId())
                .orElseThrow(() -> new IllegalStateException("No dub " + render.getDubId() + " for render " + render.getRenderId()));
        return swap(dub, layers, translations.findByProjectIdAndLanguage(dub.getProjectId(), dub.getLanguage()));
    }

    /** Pure: the layers with the dub's dialogue in place of the original lines. A line with no voiced
     * translation keeps its original sound (an uploaded recording has no voice to re-speak it). */
    static List<SoundLayer> swap(FilmDub dub, List<SoundLayer> layers, List<DialogueTranslation> lines) {
        List<SoundLayer> result = new ArrayList<>();
        Map<UUID, DialogueTranslation> byLayer = lines.stream()
                .collect(Collectors.toMap(DialogueTranslation::getLayerId, Function.identity(), (a, b) -> a));
        for (SoundLayer layer : layers) {
            if (layer.getKind() != SoundLayerKind.DIALOGUE) {
                result.add(layer);
            } else if (dub.getMode() == DubMode.TRANSLATED) {
                DialogueTranslation line = byLayer.get(layer.getLayerId());
                result.add(line != null && line.getObjectKey() != null ? spoken(layer, line) : layer);
            }
        }
        if (dub.getMode() == DubMode.OWN_VOICE && dub.getVoiceObjectKey() != null) {
            result.add(recording(dub));
        }
        return result;
    }

    private static SoundLayer spoken(SoundLayer layer, DialogueTranslation line) {
        return copy(layer)
                .prompt(line.getText())
                .bucket(line.getBucket())
                .objectKey(line.getObjectKey())
                .durationSeconds(line.getDurationSeconds())
                .build();
    }

    /** The creator's recording, from the film's first frame. Not captioned: its words are not known. */
    private static SoundLayer recording(FilmDub dub) {
        return SoundLayer.builder()
                .layerId(dub.getDubId())
                .tenantId(dub.getTenantId())
                .projectId(dub.getProjectId())
                .shotId(dub.getAnchorShotId())
                .kind(SoundLayerKind.DIALOGUE)
                .source(SoundLayerSource.UPLOADED)
                .bucket(dub.getVoiceBucket())
                .objectKey(dub.getVoiceObjectKey())
                .durationSeconds(dub.getVoiceSeconds())
                .offsetMs(0)
                .volumeDb(BigDecimal.ZERO)
                .included(true)
                .captioned(false)
                .status(FrameExtractionStatus.COMPLETED)
                .build();
    }

    private static SoundLayer.SoundLayerBuilder copy(SoundLayer layer) {
        return SoundLayer.builder()
                .layerId(layer.getLayerId())
                .tenantId(layer.getTenantId())
                .projectId(layer.getProjectId())
                .shotId(layer.getShotId())
                .kind(layer.getKind())
                .source(layer.getSource())
                .prompt(layer.getPrompt())
                .bucket(layer.getBucket())
                .objectKey(layer.getObjectKey())
                .voiceId(layer.getVoiceId())
                .emotion(layer.getEmotion())
                .captioned(layer.isCaptioned())
                .captionStyle(layer.getCaptionStyle())
                .captionFont(layer.getCaptionFont())
                .captionPosition(layer.getCaptionPosition())
                .captionSize(layer.getCaptionSize())
                .captionColour(layer.getCaptionColour())
                .requestedSeconds(layer.getRequestedSeconds())
                .durationSeconds(layer.getDurationSeconds())
                .offsetMs(layer.getOffsetMs())
                .volumeDb(layer.getVolumeDb())
                .fadeInMs(layer.getFadeInMs())
                .fadeOutMs(layer.getFadeOutMs())
                .included(layer.isIncluded())
                .status(layer.getStatus())
                .error(layer.getError())
                .createdBy(layer.getCreatedBy())
                .createdAt(layer.getCreatedAt())
                .updatedAt(layer.getUpdatedAt());
    }
}
