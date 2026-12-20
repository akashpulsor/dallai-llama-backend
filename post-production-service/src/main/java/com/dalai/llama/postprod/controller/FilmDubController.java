package com.dalai.llama.postprod.controller;

import com.dalai.llama.postprod.domain.DubLanguage;
import com.dalai.llama.postprod.domain.DubMode;
import com.dalai.llama.postprod.domain.DubScope;
import com.dalai.llama.postprod.domain.LipSyncModel;
import com.dalai.llama.postprod.dto.DubDtos.DubView;
import com.dalai.llama.postprod.dto.DubDtos.EditTranslationRequest;
import com.dalai.llama.postprod.dto.DubDtos.FilmVersionView;
import com.dalai.llama.postprod.dto.DubDtos.LanguageView;
import com.dalai.llama.postprod.dto.DubDtos.TranslateRequest;
import com.dalai.llama.postprod.dto.DubDtos.TranslationLineView;
import com.dalai.llama.postprod.dto.DubDtos.TranslationsView;
import com.dalai.llama.postprod.service.CreatorVideoEntitlementClient;
import com.dalai.llama.postprod.service.PostProductionException;
import com.dalai.llama.postprod.service.dub.DialogueTranslationService;
import com.dalai.llama.postprod.service.dub.FilmDubService;
import com.dalai.llama.postprod.web.TenantContext;
import com.dalai.llama.postprod.web.TenantContextHolder;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * A film's language versions: translate its dialogue lines (the creator checks and edits them),
 * then make a version -- the lines voiced, or the creator's own recording -- lip-synced and saved.
 * Making a version is queued; the editor polls the list until it is ready.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/post-production/projects/{projectId}/dubs")
public class FilmDubController {

    private final DialogueTranslationService translations;
    private final FilmDubService dubs;
    private final CreatorVideoEntitlementClient entitlementClient;

    @GetMapping("/languages")
    public List<LanguageView> languages() {
        return Arrays.stream(DubLanguage.values()).map(l -> new LanguageView(l.code(), l.label(), l.voiced())).toList();
    }

    @GetMapping("/translations")
    public TranslationsView lines(@PathVariable UUID projectId, @RequestParam String language) {
        DubLanguage lang = language(language);
        return new TranslationsView(lang.code(), translations.lines(TenantContextHolder.get().tenantId(), projectId, lang));
    }

    /** Translates every dialogue line (an LLM call: a few seconds, not queued). */
    @PostMapping("/translations")
    public TranslationsView translate(@PathVariable UUID projectId, @Valid @RequestBody TranslateRequest request) {
        TenantContext ctx = TenantContextHolder.get();
        entitlementClient.require(ctx.tenantId(), entitlementClient.get(ctx.tenantId()).editsEnabled(), "Language versions");
        DubLanguage lang = language(request.language());
        return new TranslationsView(lang.code(), translations.translate(ctx.tenantId(), projectId, lang));
    }

    @PutMapping("/translations/{layerId}")
    public TranslationLineView edit(@PathVariable UUID projectId, @PathVariable UUID layerId,
                                    @Valid @RequestBody EditTranslationRequest request) {
        return translations.edit(TenantContextHolder.get().tenantId(), projectId, layerId, language(request.language()), request.text());
    }

    @GetMapping
    public List<DubView> list(@PathVariable UUID projectId) {
        UUID tenantId = TenantContextHolder.get().tenantId();
        return dubs.list(tenantId, projectId).stream().map(dubs::view).toList();
    }

    /** Makes a version. {@code voice} (a recording, or a video with the voice) only for OWN_VOICE. */
    @PostMapping(consumes = "multipart/form-data")
    public DubView request(@PathVariable UUID projectId,
                           @RequestParam String language,
                           @RequestParam(defaultValue = "TRANSLATED") String mode,
                           @RequestParam(defaultValue = "SPOKEN") String scope,
                           @RequestParam(defaultValue = "STANDARD") String quality,
                           @RequestPart(value = "voice", required = false) MultipartFile voice) {
        TenantContext ctx = TenantContextHolder.get();
        entitlementClient.require(ctx.tenantId(), entitlementClient.get(ctx.tenantId()).editsEnabled(), "Language versions");
        FilmDubService.DubRequest request = new FilmDubService.DubRequest(language(language),
                parse(DubMode.class, mode), parse(DubScope.class, scope), parse(LipSyncModel.class, quality));
        return dubs.view(dubs.request(ctx.tenantId(), ctx.userId(), projectId, request, voice));
    }

    @DeleteMapping("/{dubId}")
    public ResponseEntity<Void> delete(@PathVariable UUID projectId, @PathVariable UUID dubId) {
        dubs.delete(TenantContextHolder.get().tenantId(), dubId);
        return ResponseEntity.noContent().build();
    }

    /** The film as made and its newest version in each language -- what the profile's dropdown offers. */
    @GetMapping("/versions")
    public List<FilmVersionView> versions(@PathVariable UUID projectId) {
        return dubs.versions(TenantContextHolder.get().tenantId(), projectId);
    }

    private static DubLanguage language(String code) {
        return DubLanguage.fromCode(code).orElseThrow(() -> PostProductionException.badRequest("Unknown language: " + code));
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException ex) {
            throw PostProductionException.badRequest("Unknown " + type.getSimpleName() + ": " + value);
        }
    }
}
