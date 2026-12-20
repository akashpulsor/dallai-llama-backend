package com.dalai.llama.postprod.service.dub;

import com.dalai.llama.postprod.domain.DubLanguage;
import com.dalai.llama.postprod.domain.DubMode;
import com.dalai.llama.postprod.domain.DubScope;
import com.dalai.llama.postprod.domain.entity.FilmRenderStatus;
import com.dalai.llama.postprod.domain.LipSyncModel;
import com.dalai.llama.postprod.domain.SoundLayerKind;
import com.dalai.llama.postprod.domain.entity.DialogueTranslation;
import com.dalai.llama.postprod.domain.entity.FilmDub;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.domain.entity.SoundLayer;
import com.dalai.llama.postprod.dto.DubDtos.DubView;
import com.dalai.llama.postprod.dto.DubDtos.FilmVersionView;
import com.dalai.llama.postprod.kafka.FilmDubRequestedEvent;
import com.dalai.llama.postprod.kafka.FilmDubRequestedPublisher;
import com.dalai.llama.postprod.repository.DialogueTranslationRepository;
import com.dalai.llama.postprod.repository.FilmDubRepository;
import com.dalai.llama.postprod.service.AudioGenerationResult;
import com.dalai.llama.postprod.service.DialogueSpeechService;
import com.dalai.llama.postprod.service.PostProductionException;
import com.dalai.llama.postprod.service.clip.ClipObjectStore;
import com.dalai.llama.postprod.service.clip.ClipProbe;
import com.dalai.llama.postprod.service.clip.ClipProcessingException;
import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor;
import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor.SplicedSpan;
import com.dalai.llama.postprod.service.clip.FilmAssemblyService;
import com.dalai.llama.postprod.service.clip.FilmAudioTrack;
import com.dalai.llama.postprod.service.clip.ShotClipVersionService;
import com.dalai.llama.postprod.service.clip.finish.FilmCut;
import com.dalai.llama.postprod.service.sound.SoundLayerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A film in another language, saved as a version of it.
 *
 * <p>{@link #request} checks what the dub needs (a combined film; checked translations, or the
 * creator's recording) and queues it. The worker ({@link #run}) then:
 * <ol>
 *   <li>voices each translated line in the line's own voice and emotion with eleven_v3, which speaks
 *   the Indian languages -- reusing audio already made for the same words and voice;</li>
 *   <li>rebuilds the film exactly as the original was finished, with the dialogue swapped
 *   ({@link DubLayers}) -- music, effects and text captions as they were, spoken captions in the new
 *   language;</li>
 *   <li>lip-syncs it: the stretches where someone speaks ({@link DubSpans}), or the whole film, each
 *   sent with the dialogue alone and spliced back over the picture, the full mix kept as the sound.
 *   A stretch the model cannot sync (no face in it) keeps its picture and is noted.</li>
 * </ol>
 * The result is a film_render with a language: a version, never the project's "latest film".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FilmDubService {

    /** Our voices' model for translated lines: it speaks Bengali, Telugu, Marathi and the rest. */
    static final String DUB_TTS_MODEL = "eleven_v3";
    static final long MAX_VOICE_BYTES = 200L * 1024 * 1024;

    private final FilmDubRepository dubs;
    private final DialogueTranslationRepository translations;
    private final DialogueTranslationService translationService;
    private final FilmAssemblyService films;
    private final SoundLayerService soundLayers;
    private final DubLayers dubLayers;
    private final DialogueSpeechService speech;
    private final DubLipSync lipSync;
    private final FfmpegClipProcessor ffmpeg;
    private final ClipObjectStore objectStore;
    private final ShotClipVersionService clipVersions;
    private final FilmDubRequestedPublisher publisher;

    /** What the creator asked for. {@code voice} is required for OWN_VOICE and ignored otherwise. */
    public record DubRequest(DubLanguage language, DubMode mode, DubScope scope, LipSyncModel model) {
    }

    @Transactional
    public FilmDub request(UUID tenantId, UUID userId, UUID projectId, DubRequest request, MultipartFile voice) {
        FilmRender base = films.latestFinished(projectId)
                .filter(render -> tenantId.equals(render.getTenantId()))
                .orElseThrow(() -> PostProductionException.badRequest("Combine the film first: a language version is made from it"));
        List<FilmCut> cuts = FilmCut.read(base.getCuts());
        if (cuts.isEmpty()) {
            throw PostProductionException.badRequest("Recombine the film first: this one was made before cut points were kept");
        }
        UUID dubId = UUID.randomUUID();
        FilmDub.FilmDubBuilder dub = FilmDub.builder()
                .dubId(dubId)
                .tenantId(tenantId)
                .projectId(projectId)
                .createdBy(userId)
                .language(request.language().code())
                .mode(request.mode())
                .scope(request.scope())
                .lipsyncModel(request.model().modelId())
                .status(FilmRenderStatus.QUEUED)
                .stage("Waiting its turn")
                .anchorShotId(cuts.get(0).shotId())
                .createdAt(OffsetDateTime.now());
        if (request.mode() == DubMode.TRANSLATED) {
            requireTranslations(tenantId, projectId, request.language());
        } else {
            String key = "dubs/%s/voice%s".formatted(dubId, extension(voice));
            uploadVoice(voice, key);
            dub.voiceBucket(objectStore.bucket()).voiceObjectKey(key);
        }
        FilmDub saved = dubs.save(dub.build());
        // After commit, for the reason FilmAssemblyService.request gives.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    publisher.publish(new FilmDubRequestedEvent(dubId, tenantId.toString()));
                    log.info("Queued a language version dubId={} projectId={} language={} mode={}",
                            dubId, projectId, request.language().code(), request.mode());
                } catch (RuntimeException ex) {
                    log.warn("Could not queue the language version dubId={}: {}", dubId, ex.getMessage());
                    fail(dubId, "Could not queue it: " + ex.getMessage());
                }
            }
        });
        return saved;
    }

    private void requireTranslations(UUID tenantId, UUID projectId, DubLanguage language) {
        if (!language.voiced()) {
            throw PostProductionException.badRequest(language.label() + " is not one our voices speak yet: dub it with your own voice instead");
        }
        var lines = translationService.lines(tenantId, projectId, language);
        if (lines.isEmpty()) {
            throw PostProductionException.badRequest("This film has no dialogue lines. Add some, or dub with your own voice");
        }
        long untranslated = lines.stream().filter(line -> line.translation() == null || line.translation().isBlank()).count();
        if (untranslated > 0) {
            throw PostProductionException.badRequest("Translate the lines first: %d of %d have no %s yet"
                    .formatted(untranslated, lines.size(), language.label()));
        }
    }

    // ---------------------------------------------------------------- the worker

    /** The consumer's work. Failures are recorded on the dub, never thrown back into Kafka. Only a
     * QUEUED dub runs: one redelivered mid-way is not started twice (and paid for twice). */
    public void run(UUID dubId) {
        FilmDub dub = dubs.findById(dubId).orElse(null);
        if (dub == null || dub.getStatus() != FilmRenderStatus.QUEUED) {
            log.info("Skipping language version dubId={} -- unknown or already started", dubId);
            return;
        }
        update(dubId, d -> {
            d.setStatus(FilmRenderStatus.PROCESSING);
            d.setStage(d.getMode() == DubMode.TRANSLATED ? "Voicing the lines" : "Reading your recording");
        });
        Path workDir = ffmpeg.createWorkDir("dub-" + dubId);
        List<String> notes = new ArrayList<>();
        try {
            if (dub.getMode() == DubMode.TRANSLATED) {
                notes.addAll(voiceLines(dub, workDir));
            } else {
                measureRecording(dub, workDir);
            }

            update(dubId, d -> d.setStage("Building the film"));
            FilmRender base = films.latestFinished(dub.getProjectId())
                    .orElseThrow(() -> new ClipProcessingException("The film this version is made from is gone"));
            FilmRender render = films.requestDubRender(dubs.findById(dubId).orElseThrow(), base);
            update(dubId, d -> d.setRenderId(render.getRenderId()));
            films.assemble(render.getRenderId());

            update(dubId, d -> d.setStage("Lip-syncing"));
            notes.addAll(lipSync(dubs.findById(dubId).orElseThrow(), films.renders(List.of(render.getRenderId())).get(0), workDir));

            String note = notes.isEmpty() ? null : String.join(" ", notes);
            update(dubId, d -> {
                d.setStatus(FilmRenderStatus.COMPLETED);
                d.setStage(null);
                d.setNotes(note);
                d.setCompletedAt(OffsetDateTime.now());
            });
            log.info("Made a language version dubId={} language={}", dubId, dub.getLanguage());
        } catch (RuntimeException ex) {
            log.warn("Language version failed dubId={}: {}", dubId, ex.getMessage());
            fail(dubId, ex.getMessage());
        } finally {
            ffmpeg.deleteQuietly(workDir);
        }
    }

    /** Speaks every translated line that has no audio for its current words and voice yet. */
    private List<String> voiceLines(FilmDub dub, Path workDir) {
        DubLanguage language = DubLanguage.fromCode(dub.getLanguage()).orElseThrow();
        Map<UUID, DialogueTranslation> byLayer = translations.findByProjectIdAndLanguage(dub.getProjectId(), dub.getLanguage()).stream()
                .collect(Collectors.toMap(DialogueTranslation::getLayerId, Function.identity(), (a, b) -> a));
        List<SoundLayer> lines = translationService.dialogue(dub.getTenantId(), dub.getProjectId());
        int kept = 0;
        for (SoundLayer layer : lines) {
            DialogueTranslation line = byLayer.get(layer.getLayerId());
            if (line == null || line.getText() == null || line.getText().isBlank()) {
                throw new ClipProcessingException("A line has no " + language.label() + " translation: translate the lines again");
            }
            if (layer.getVoiceId() == null || layer.getVoiceId().isBlank()) {
                kept++;
                continue;
            }
            if (line.voicedAs(layer.getVoiceId())) continue;
            AudioGenerationResult spoken = speech.speak(dub.getTenantId(), dub.getProjectId(),
                    "dub-line-%s-%s".formatted(line.getTranslationId(), Integer.toHexString((line.getText() + layer.getVoiceId()).hashCode())),
                    layer.getVoiceId(), line.getText(), layer.getEmotion(), DUB_TTS_MODEL);
            Path audio = workDir.resolve("line-" + line.getTranslationId() + ".mp3");
            clipVersions.fetch(spoken.audioUrl(), audio);
            ClipProbe probe = ffmpeg.probe(audio);
            String key = "dubs/lines/%s-%s.mp3".formatted(line.getTranslationId(), UUID.randomUUID());
            objectStore.upload(key, audio, "audio/mpeg");
            saveVoiced(line.getTranslationId(), key, line.getText(), layer.getVoiceId(), probe.durationSeconds());
        }
        return kept == 0 ? List.of()
                : List.of("%d line%s you recorded yourself kept %s original sound: re-record %s in %s and upload it to change %s."
                        .formatted(kept, kept == 1 ? "" : "s", kept == 1 ? "its" : "their", kept == 1 ? "it" : "them",
                                language.label(), kept == 1 ? "it" : "them"));
    }

    private void measureRecording(FilmDub dub, Path workDir) {
        Path voice = workDir.resolve("voice" + extensionOf(dub.getVoiceObjectKey()));
        objectStore.download(dub.getVoiceBucket(), dub.getVoiceObjectKey(), voice);
        ClipProbe probe = ffmpeg.probe(voice);
        if (!probe.hasAudio() || probe.durationSeconds() == null || probe.durationSeconds().signum() <= 0) {
            throw new ClipProcessingException("Your recording has no sound we can use");
        }
        update(dub.getDubId(), d -> d.setVoiceSeconds(probe.durationSeconds().setScale(3, RoundingMode.HALF_UP)));
    }

    /** Lip-syncs the dubbed film's spoken stretches (or all of it) and puts them back. */
    private List<String> lipSync(FilmDub dub, FilmRender render, Path workDir) {
        Path film = workDir.resolve("film.mp4");
        objectStore.download(render.getBucket(), render.getObjectKey(), film);
        ClipProbe filmProbe = ffmpeg.probe(film);
        double filmSeconds = filmProbe.durationSeconds().doubleValue();

        // The dialogue alone, where the film plays it: what the lip-sync model listens to.
        Map<UUID, Double> shotStarts = FilmCut.read(render.getCuts()).stream()
                .collect(Collectors.toMap(FilmCut::shotId, FilmCut::startSeconds, (a, b) -> a, LinkedHashMap::new));
        List<SoundLayer> spoken = dubLayers.forFilm(render, soundLayers.includedForFilm(dub.getProjectId())).stream()
                .filter(layer -> layer.getKind() == SoundLayerKind.DIALOGUE && layer.isIncluded() && layer.getObjectKey() != null)
                .filter(layer -> shotStarts.containsKey(layer.getShotId()))
                .toList();
        List<FilmAudioTrack> tracks = new ArrayList<>();
        List<DubSpans.Span> speech = new ArrayList<>();
        for (SoundLayer layer : spoken) {
            double start = shotStarts.get(layer.getShotId()) + layer.getOffsetMs() / 1000.0;
            double length = layer.getDurationSeconds() == null ? 0 : layer.getDurationSeconds().doubleValue();
            tracks.add(new FilmAudioTrack(objectStore.internalPresignedUrl(layer.getBucket(), layer.getObjectKey()),
                    Math.round(start * 1000), layer.getVolumeDb() == null ? 0 : layer.getVolumeDb().doubleValue(), 0, 0, null));
            speech.add(new DubSpans.Span(start, start + length));
        }
        if (tracks.isEmpty()) {
            return List.of("Nobody speaks in this film, so nothing was lip-synced.");
        }
        Path voice = workDir.resolve("dialogue.wav");
        ffmpeg.audioTrack(tracks, filmSeconds, voice);

        List<DubSpans.Span> spans;
        if (dub.getScope() == DubScope.WHOLE) {
            spans = DubSpans.whole(filmSeconds);
        } else if (dub.getMode() == DubMode.OWN_VOICE) {
            spans = DubSpans.spoken(ffmpeg.speechSpans(voice, filmSeconds).stream()
                    .map(span -> new DubSpans.Span(span[0], span[1])).toList(), filmSeconds);
        } else {
            spans = DubSpans.spoken(speech, filmSeconds);
        }
        if (spans.isEmpty()) {
            return List.of("No speech was heard, so nothing was lip-synced.");
        }

        LipSyncModel model = modelOf(dub.getLipsyncModel());
        List<SplicedSpan> synced = new ArrayList<>();
        int skipped = 0;
        double sent = 0;
        for (int i = 0; i < spans.size(); i++) {
            DubSpans.Span span = spans.get(i);
            update(dub.getDubId(), stage("Lip-syncing", i + 1, spans.size()));
            try {
                Path picture = workDir.resolve("span-%d.mp4".formatted(i));
                Path sound = workDir.resolve("span-%d.wav".formatted(i));
                ffmpeg.cutPicture(film, span.start(), span.seconds(), picture);
                ffmpeg.cutAudio(voice, span.start(), span.seconds(), sound);
                String pictureKey = "dubs/%s/span-%d.mp4".formatted(dub.getDubId(), i);
                String soundKey = "dubs/%s/span-%d.wav".formatted(dub.getDubId(), i);
                objectStore.upload(pictureKey, picture, "video/mp4");
                objectStore.upload(soundKey, sound, "audio/wav");
                sent += span.seconds();
                String url = lipSync.sync(dub.getTenantId(), dub.getProjectId(), model,
                        objectStore.presignedUrl(objectStore.bucket(), pictureKey),
                        objectStore.presignedUrl(objectStore.bucket(), soundKey), span.seconds(),
                        "dub-sync-%s-%d".formatted(dub.getDubId(), i));
                Path result = workDir.resolve("synced-%d.mp4".formatted(i));
                clipVersions.fetch(url, result);
                if (!ffmpeg.probe(result).isPlayable()) throw new ClipProcessingException("not playable");
                synced.add(new SplicedSpan(span.start(), span.end(), result));
            } catch (RuntimeException ex) {
                skipped++;
                log.warn("Could not lip-sync span {} of dubId={}: {}", i, dub.getDubId(), ex.getMessage());
            }
        }
        double sentSeconds = sent;
        update(dub.getDubId(), d -> d.setLipsyncSeconds(BigDecimal.valueOf(sentSeconds).setScale(3, RoundingMode.HALF_UP)));
        if (synced.isEmpty()) {
            throw new ClipProcessingException("Lip-sync failed on every spoken part. Check that faces are visible, then try again");
        }

        Path output = workDir.resolve("film-synced.mp4");
        ffmpeg.splice(film, synced, filmSeconds, render.getWidth(), render.getHeight(), ffmpeg.frameRate(film), output);
        ClipProbe probe = ffmpeg.probe(output);
        if (!probe.isPlayable()) throw new ClipProcessingException("The lip-synced film is not playable");
        String key = "films/%s/%s-synced.mp4".formatted(dub.getProjectId(), render.getRenderId());
        objectStore.upload(key, output);
        films.replaceVideo(render.getRenderId(), key, probe);
        return skipped == 0 ? List.of()
                : List.of("%d of %d spoken parts could not be lip-synced (often no clear face) and keep their original picture."
                        .formatted(skipped, spans.size()));
    }

    private static Consumer<FilmDub> stage(String what, int part, int parts) {
        return d -> d.setStage(parts > 1 ? "%s part %d of %d".formatted(what, part, parts) : what);
    }

    static LipSyncModel modelOf(String modelId) {
        for (LipSyncModel model : LipSyncModel.values()) {
            if (model.modelId().equals(modelId)) return model;
        }
        return LipSyncModel.STANDARD;
    }

    // ---------------------------------------------------------------- reads

    public List<FilmDub> list(UUID tenantId, UUID projectId) {
        return dubs.findByTenantIdAndProjectIdOrderByCreatedAtDesc(tenantId, projectId);
    }

    public Optional<FilmDub> find(UUID tenantId, UUID dubId) {
        return dubs.findByDubIdAndTenantId(dubId, tenantId);
    }

    public DubView view(FilmDub dub) {
        DubLanguage language = DubLanguage.fromCode(dub.getLanguage()).orElse(null);
        FilmRender render = dub.getStatus() == FilmRenderStatus.COMPLETED && dub.getRenderId() != null
                ? films.renders(List.of(dub.getRenderId())).stream().findFirst().orElse(null) : null;
        return new DubView(dub.getDubId(), dub.getLanguage(), language == null ? dub.getLanguage() : language.label(),
                dub.getMode().name(), dub.getScope().name(), modelOf(dub.getLipsyncModel()).name(),
                dub.getStatus().name(), dub.getStage(),
                render == null ? null : films.playableUrl(render),
                render == null ? null : render.getDurationSeconds(),
                dub.getLipsyncSeconds(), dub.getNotes(), dub.getLastError(), dub.getCreatedAt(), dub.getCompletedAt());
    }

    /** Deletes a version (and its film). One still being made is left to finish. */
    @Transactional
    public void delete(UUID tenantId, UUID dubId) {
        FilmDub dub = find(tenantId, dubId).orElseThrow(() -> PostProductionException.notFound("No such language version"));
        if (!dub.getStatus().isTerminal()) {
            throw PostProductionException.badRequest("This version is still being made: delete it once it finishes");
        }
        dubs.delete(dub);
    }

    /**
     * What a profile can play: the film as made, then the newest finished version in each language.
     * Each new dub in a language replaces the last one shown for it.
     */
    public List<FilmVersionView> versions(UUID tenantId, UUID projectId) {
        List<FilmVersionView> versions = new ArrayList<>();
        films.latestFinished(projectId).filter(render -> tenantId.equals(render.getTenantId()))
                .ifPresent(render -> versions.add(new FilmVersionView(null, "Original", render.getRenderId(), films.playableUrl(render))));
        if (versions.isEmpty()) return versions;
        Map<String, FilmDub> newestByLanguage = new LinkedHashMap<>();
        for (FilmDub dub : dubs.findByProjectIdAndStatusOrderByCreatedAtDesc(projectId, FilmRenderStatus.COMPLETED)) {
            if (tenantId.equals(dub.getTenantId()) && dub.getRenderId() != null) newestByLanguage.putIfAbsent(dub.getLanguage(), dub);
        }
        Map<UUID, FilmRender> renders = films.renders(newestByLanguage.values().stream().map(FilmDub::getRenderId).toList()).stream()
                .filter(render -> render.getStatus() == FilmRenderStatus.COMPLETED && render.getObjectKey() != null)
                .collect(Collectors.toMap(FilmRender::getRenderId, Function.identity()));
        newestByLanguage.values().stream()
                .sorted(Comparator.comparing(dub -> DubLanguage.fromCode(dub.getLanguage()).map(Enum::ordinal).orElse(99)))
                .forEach(dub -> {
                    FilmRender render = renders.get(dub.getRenderId());
                    if (render == null) return;
                    String label = DubLanguage.fromCode(dub.getLanguage()).map(DubLanguage::label).orElse(dub.getLanguage());
                    versions.add(new FilmVersionView(dub.getLanguage(), label, render.getRenderId(), films.playableUrl(render)));
                });
        return versions;
    }

    // ---------------------------------------------------------------- helpers

    private void uploadVoice(MultipartFile voice, String key) {
        if (voice == null || voice.isEmpty()) {
            throw PostProductionException.badRequest("Upload your recording to dub with your own voice");
        }
        if (voice.getSize() > MAX_VOICE_BYTES) {
            throw PostProductionException.badRequest("The recording must be 200 MB or smaller");
        }
        String type = voice.getContentType() == null ? "" : voice.getContentType().toLowerCase(Locale.ROOT);
        if (!type.startsWith("audio/") && !type.startsWith("video/")) {
            throw PostProductionException.badRequest("Upload a sound recording (or a video with your voice)");
        }
        Path workDir = ffmpeg.createWorkDir("dub-voice-upload");
        try {
            Path target = workDir.resolve("voice");
            voice.transferTo(target);
            objectStore.upload(key, target, type);
        } catch (IOException ex) {
            throw PostProductionException.badRequest("Could not read the recording");
        } finally {
            ffmpeg.deleteQuietly(workDir);
        }
    }

    static String extension(MultipartFile file) {
        String name = file == null || file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        return extensionOf(name);
    }

    static String extensionOf(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
        return extension.matches("\\.[a-z0-9]{2,5}") ? extension : ".m4a";
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveVoiced(UUID translationId, String key, String text, String voiceId, BigDecimal seconds) {
        translations.findById(translationId).ifPresent(line -> {
            line.setBucket(objectStore.bucket());
            line.setObjectKey(key);
            line.setVoicedText(text);
            line.setVoicedVoiceId(voiceId);
            line.setDurationSeconds(seconds == null ? null : seconds.setScale(3, RoundingMode.HALF_UP));
            line.setUpdatedAt(OffsetDateTime.now());
            translations.save(line);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void update(UUID dubId, Consumer<FilmDub> change) {
        dubs.findById(dubId).ifPresent(dub -> {
            change.accept(dub);
            dubs.save(dub);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(UUID dubId, String reason) {
        update(dubId, dub -> {
            dub.setStatus(FilmRenderStatus.FAILED);
            dub.setStage(null);
            dub.setLastError(reason);
            dub.setCompletedAt(OffsetDateTime.now());
        });
    }
}
