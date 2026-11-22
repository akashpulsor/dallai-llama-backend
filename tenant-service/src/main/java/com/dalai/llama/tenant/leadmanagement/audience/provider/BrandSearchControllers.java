package com.dalai.llama.tenant.leadmanagement.audience.provider;

import com.dalai.llama.tenant.domain.entity.Tenant;
import com.dalai.llama.tenant.service.TenantService;
import com.dalai.llama.tenant.showcase.domain.ShowcaseIndustry;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.UUID;

/** Brand search for creators and its credit view for ops (rule 42). */
public final class BrandSearchControllers {

    private BrandSearchControllers() {
    }

    /** Tenant from the JWT; under {@code /api/v1/tenants/me/**}. */
    @RestController
    @RequiredArgsConstructor
    @RequestMapping("/api/v1/tenants/me/outreach")
    public static class MyBrandSearchController {

        private final TenantService tenantService;
        private final BrandSearchService brands;
        private final PeopleSearchService people;
        private final ApolloProperties apollo;
        private final HunterProperties hunter;

        public record Directories(boolean people, boolean companies) {
        }

        /** Which directories are switched on (an API key is set), so the page shows only those. */
        @GetMapping("/directories")
        public ResponseEntity<Directories> directories() {
            return ResponseEntity.ok(new Directories(apollo.peopleConfigured(), hunter.configured() || apollo.configured()));
        }

        @GetMapping("/people-search")
        public ResponseEntity<PeopleSearchService.SearchResult> searchPeople(@AuthenticationPrincipal Jwt jwt,
                                                                             @RequestParam(required = false) ShowcaseIndustry industry,
                                                                             @RequestParam(required = false) String country,
                                                                             @RequestParam(required = false) String title,
                                                                             @RequestParam(required = false) String q) {
            if (country != null && country.length() > 2) throw new IllegalArgumentException("Use a two-letter country code");
            if ((title != null && title.length() > 80) || (q != null && q.length() > 120)) throw new IllegalArgumentException("Keep the search shorter");
            return ResponseEntity.of(tenant(jwt).map(t -> people.search(new PeopleSearchService.SearchRequest(industry, country, title, q))));
        }

        /** Adds people to an audience, revealing emails while this month's free lookups last. */
        @PostMapping("/audiences/{audienceId}/add-people")
        public ResponseEntity<PeopleSearchService.AddResult> addPeople(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID audienceId,
                                                                       @Valid @RequestBody PeopleSearchService.AddRequest request) {
            return ResponseEntity.of(tenant(jwt).map(t -> people.addToAudience(t.getId(), audienceId, request)));
        }

        @GetMapping("/brand-search")
        public ResponseEntity<BrandSearchService.SearchResult> search(@AuthenticationPrincipal Jwt jwt,
                                                                      @RequestParam(required = false) ShowcaseIndustry industry,
                                                                      @RequestParam(required = false) String country,
                                                                      @RequestParam(required = false) String q,
                                                                      @RequestParam(required = false) com.dalai.llama.tenant.leadmanagement.audience.CompanySize size) {
            if (country != null && country.length() > 2) throw new IllegalArgumentException("Use a two-letter country code");
            if (q != null && q.length() > 120) throw new IllegalArgumentException("Keep the search under 120 characters");
            return ResponseEntity.of(tenant(jwt).map(t -> brands.search(new BrandSearchService.SearchRequest(industry, country, q, size))));
        }

        /** Looks up the chosen companies' emails (once, shared) and adds them as leads. */
        @PostMapping("/audiences/{audienceId}/add-companies")
        public ResponseEntity<BrandSearchService.AddResult> add(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID audienceId,
                                                                @Valid @RequestBody BrandSearchService.AddRequest request) {
            return ResponseEntity.of(tenant(jwt).map(t -> brands.addToAudience(t.getId(), audienceId, request)));
        }

        /** Finds emails for the audience's leads that have none, by their website (credits, shared). */
        @PostMapping("/audiences/{audienceId}/find-emails")
        public ResponseEntity<BrandSearchService.FindEmailsResult> findEmails(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID audienceId) {
            return ResponseEntity.of(tenant(jwt).map(t -> brands.findEmails(t.getId(), audienceId)));
        }

        private Optional<Tenant> tenant(Jwt jwt) {
            return jwt == null ? Optional.empty() : tenantService.findByAdminUserId(jwt.getSubject());
        }
    }

    /** Ops: provider credits this month. */
    @RestController
    @RequiredArgsConstructor
    @RequestMapping("/api/v1/internal/admin/tenants/outreach/brand-directory")
    public static class AdminBrandSearchController {

        private final BrandSearchService brands;
        private final PeopleSearchService people;
        private final BrandDirectoryImportService directoryImport;

        /** Bootstrapping: upload brand contacts into the shared directory (creator CSV columns + country). */
        @org.springframework.web.bind.annotation.PostMapping(path = "/import", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
        public ResponseEntity<BrandDirectoryImportService.ImportReport> importDirectory(
                @org.springframework.web.bind.annotation.RequestPart("file") org.springframework.web.multipart.MultipartFile file) throws java.io.IOException {
            return ResponseEntity.ok(directoryImport.importCsv(file.getBytes()));
        }

        /** One brand typed in by ops; its email and phone are optional (found later). */
        @org.springframework.web.bind.annotation.PostMapping("/brands")
        public ResponseEntity<BrandDirectoryImportService.AddBrandResult> addBrand(
                @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody BrandDirectoryImportService.AddBrandRequest request) {
            return ResponseEntity.ok(directoryImport.addBrand(request));
        }

        @GetMapping("/credits")
        public ResponseEntity<BrandSearchService.Credits> credits() {
            return ResponseEntity.ok(brands.credits());
        }

        @GetMapping("/people-credits")
        public ResponseEntity<PeopleSearchService.Credits> peopleCredits() {
            return ResponseEntity.ok(people.credits());
        }
    }
}
