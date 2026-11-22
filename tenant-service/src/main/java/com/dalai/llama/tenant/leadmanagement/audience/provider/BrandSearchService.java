package com.dalai.llama.tenant.leadmanagement.audience.provider;

import com.dalai.llama.tenant.common.token.PublicTokens;
import com.dalai.llama.tenant.leadmanagement.audience.AudienceStore;
import com.dalai.llama.tenant.leadmanagement.audience.CompanySize;
import com.dalai.llama.tenant.leadmanagement.audience.ContactPointValues;
import com.dalai.llama.tenant.leadmanagement.audience.provider.BrandSearchStore.Company;
import com.dalai.llama.tenant.leadmanagement.audience.provider.BrandSearchStore.CompanyContact;
import com.dalai.llama.tenant.leadmanagement.outreach.RecipientHasher;
import com.dalai.llama.tenant.showcase.domain.ShowcaseIndustry;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Rule 42: a shared brand directory, filled from Hunter.io when it has a key, else Apollo.io's free
 * company search (no emails: creators add the contact on each lead). Creators search by industry, country
 * and keywords; a search reaches the provider only when nobody ran it in the last
 * {@code searchCacheDays} (company search is free). Adding companies to an audience looks up their
 * emails once (credits) and keeps them for every creator after; the monthly credit cap stops
 * lookups, never cached results. Provider results become a creator's leads only on "add"
 * (AUDIENCE_PROVIDER §14), and then follow every outreach rule like uploaded leads. */
@Slf4j
@Service
@RequiredArgsConstructor
public class BrandSearchService {

    static final String PROVIDER = "HUNTER";
    static final int MAX_ADD = 25;

    private final HunterProperties properties;
    private final HunterClient hunter;
    private final ApolloProperties apolloProperties;
    private final ApolloClient apollo;
    private final BrandSearchStore store;
    private final AudienceStore audiences;
    private final RecipientHasher hasher;
    private final Clock clock;

    /** {@code size} null = any size; set, only brands known to be that size. */
    public record SearchRequest(ShowcaseIndustry industry, @Size(max = 2) String countryCode, @Size(max = 120) String query, CompanySize size) {
        public SearchRequest(ShowcaseIndustry industry, String countryCode, String query) {
            this(industry, countryCode, query, null);
        }
    }

    public record CompanyView(UUID id, String name, String domain, ShowcaseIndustry industry, String countryCode, Integer emailsAvailable,
                              int contactsKnown, boolean contactsLookedUp, CompanySize size) {
    }

    public record Credits(boolean configured, int monthlyCredits, int usedThisMonth, int leftThisMonth) {
    }

    /** {@code notice}: set when the outside provider couldn't answer; results then come from the directory. */
    public record SearchResult(List<CompanyView> companies, boolean fromDirectory, Credits credits, String notice) {
        public SearchResult(List<CompanyView> companies, boolean fromDirectory, Credits credits) {
            this(companies, fromDirectory, credits, null);
        }
    }

    public record AddRequest(@NotEmpty @Size(max = MAX_ADD) List<UUID> companyIds) {
    }

    public record AddResult(int companiesAdded, int contactsAdded, int companiesWithoutContacts, int skippedNoCredits, Credits credits) {
    }

    @Transactional
    public SearchResult search(SearchRequest r) {
        String country = r.countryCode() == null || r.countryCode().isBlank() ? null : r.countryCode().trim().toUpperCase(Locale.ROOT);
        String query = blankToNull(r.query());
        String key = PublicTokens.sha256Hex(PROVIDER + "|" + r.industry() + "|" + country + "|"
                + (query == null ? "" : query.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ")));
        Instant now = clock.instant();
        if (r.industry() == null && country == null && query == null) {
            throw new IllegalArgumentException("Choose an industry or a country, or type what you're looking for");
        }
        List<Company> directory = store.directory(r.industry(), country, query, r.size(), 25);
        if (store.freshSearch(key, now.minus(Duration.ofDays(properties.searchCacheDays())))) {
            return new SearchResult(views(merge(directory, store.searchResults(key)), r.size()), true, credits());
        }
        if (!properties.configured() && !apolloProperties.configured()) {
            return new SearchResult(views(directory, r.size()), true, credits());
        }
        try {
            fromProvider(key, r, country, query);
        } catch (RuntimeException e) {
            log.warn("Brand search provider failed ({}); serving the directory", e.getMessage());
            return new SearchResult(views(directory, r.size()), true, credits(),
                    "Brand search outside Dalai Llama is unavailable right now; showing brands we already have.");
        }
        return new SearchResult(views(merge(directory, store.searchResults(key)), r.size()), false, credits());
    }

    /** Directory brands first (they usually come with contacts), then the provider's, without repeats. */
    private static List<Company> merge(List<Company> first, List<Company> second) {
        java.util.Map<UUID, Company> byId = new java.util.LinkedHashMap<>();
        first.forEach(c -> byId.put(c.id(), c));
        second.forEach(c -> byId.putIfAbsent(c.id(), c));
        return List.copyOf(byId.values());
    }

    private void fromProvider(String key, SearchRequest r, String country, String query) {
        List<UUID> ids = new ArrayList<>();
        if (properties.configured()) {
            List<String> industries = r.industry() == null ? List.of() : properties.industries().getOrDefault(r.industry(), List.of());
            for (HunterClient.DiscoveredCompany c : hunter.discover(industries, country, query)) {
                if (c.domain() == null || c.domain().isBlank()) continue;
                ids.add(store.upsertCompany(c.domain(), c.organization(), r.industry(), country, c.emailsTotal(), PROVIDER));
            }
        } else {
            List<String> tags = new ArrayList<>();
            if (r.industry() != null) tags.add(r.industry().name().replace('_', ' ').toLowerCase(Locale.ROOT));
            if (query != null) tags.add(query);
            for (ApolloClient.Organization o : apollo.searchOrganizations(tags, country == null ? null : PeopleSearchService.countryName(country),
                    apolloProperties.perPage())) {
                ids.add(store.upsertCompany(o.domain(), o.name(), r.industry(), country, 0, "APOLLO"));
            }
        }
        store.saveSearch(key, properties.configured() ? PROVIDER : "APOLLO", describe(r.industry(), country, query), ids, clock.instant());
    }

    @Transactional
    public AddResult addToAudience(UUID tenantId, UUID audienceId, AddRequest request) {
        if (!audiences.owns(tenantId, audienceId)) throw new IllegalArgumentException("Unknown audience");
        Instant now = clock.instant();
        int added = 0, contactsAdded = 0, without = 0, skipped = 0;
        for (Company company : store.companies(new LinkedHashSet<>(request.companyIds()))) {
            List<CompanyContact> contacts = store.contacts(company.id());
            boolean stale = company.contactsFetchedAt() == null
                    || company.contactsFetchedAt().isBefore(now.minus(Duration.ofDays(properties.contactsCacheDays())));
            if (contacts.isEmpty() && stale && properties.configured() && credits().leftThisMonth() >= properties.emailsPerCompany()) {
                fetchContacts(company, now);
                contacts = store.contacts(company.id());
            }
            if (contacts.isEmpty()) {
                // No email known (Apollo's free plan, or this month's lookups are used up): the company
                // still joins the audience and the creator adds the contact on the lead.
                UUID lead = audiences.createLead(tenantId, null, null, company.name(), company.industry(), "https://" + company.domain(),
                        company.size(), now);
                audiences.addMember(audienceId, lead);
                added++;
                without++;
                continue;
            }
            Set<UUID> points = new LinkedHashSet<>();
            contacts.forEach(c -> points.add(c.contactPointId()));
            List<UUID> owners = audiences.leadsOwning(tenantId, points);
            CompanyContact best = contacts.get(0);
            UUID lead;
            if (owners.isEmpty()) {
                lead = audiences.createLead(tenantId, best.fullName(), best.position(), company.name(), company.industry(),
                        "https://" + company.domain(), company.size(), now);
            } else {
                lead = owners.get(0);
                if (owners.size() > 1) audiences.merge(tenantId, lead, owners.subList(1, owners.size()));
                audiences.fillBlanks(lead, best.fullName(), best.position(), company.name(), company.industry(), "https://" + company.domain(),
                        company.size());
            }
            for (UUID point : points) if (audiences.link(tenantId, lead, point)) contactsAdded++;
            audiences.addMember(audienceId, lead);
            added++;
        }
        return new AddResult(added, contactsAdded, without, skipped, credits());
    }

    /** {@code found}: leads that got an email; {@code noWebsite}: skipped, nothing to search by;
     * {@code notFound}: searched, nobody known at that company; {@code outOfCredits}: not searched,
     * this month's lookups are used up; {@code configured}: false when no email provider is set up. */
    public record FindEmailsResult(int checked, int found, int noWebsite, int notFound, int outOfCredits, boolean configured, Credits credits) {
    }

    /** "Find missing emails": for up to {@link #MAX_ADD} leads in the audience with no usable email,
     * look up people at the lead's website domain (the shared directory first, then Hunter, credits
     * permitting) and link what's found to the lead. A contact another of the creator's leads
     * already has folds that lead into this one, as an uploaded row would. */
    @Transactional
    public FindEmailsResult findEmails(UUID tenantId, UUID audienceId) {
        if (!audiences.owns(tenantId, audienceId)) throw new IllegalArgumentException("Unknown audience");
        Instant now = clock.instant();
        int checked = 0, found = 0, noWebsite = 0, notFound = 0, outOfCredits = 0;
        for (AudienceStore.LeadRow lead : audiences.leadsWithoutEmail(tenantId, audienceId, MAX_ADD)) {
            checked++;
            String domain = domainOf(lead.website());
            if (domain == null) { noWebsite++; continue; }
            Company company = store.byDomain(domain).orElseGet(() -> store.company(
                    store.upsertCompany(domain, lead.company(), lead.industry(), null, 0, PROVIDER)).orElseThrow());
            List<CompanyContact> contacts = store.contacts(company.id());
            boolean stale = company.contactsFetchedAt() == null
                    || company.contactsFetchedAt().isBefore(now.minus(Duration.ofDays(properties.contactsCacheDays())));
            if (contacts.isEmpty() && stale && properties.configured()) {
                if (credits().leftThisMonth() < properties.emailsPerCompany()) { outOfCredits++; continue; }
                fetchContacts(company, now);
                contacts = store.contacts(company.id());
            }
            if (contacts.isEmpty()) { notFound++; continue; }
            Set<UUID> points = new LinkedHashSet<>();
            contacts.forEach(c -> points.add(c.contactPointId()));
            List<UUID> others = audiences.leadsOwning(tenantId, points).stream().filter(id -> !id.equals(lead.id())).toList();
            if (!others.isEmpty()) audiences.merge(tenantId, lead.id(), others);
            CompanyContact best = contacts.get(0);
            audiences.fillBlanks(lead.id(), best.fullName(), best.position(), company.name(), company.industry(), null, company.size());
            for (UUID point : points) audiences.link(tenantId, lead.id(), point);
            found++;
        }
        return new FindEmailsResult(checked, found, noWebsite, notFound, outOfCredits, properties.configured(), credits());
    }

    /** "https://www.Hearth-Foods.in/about" → "hearth-foods.in"; null when there's no usable domain. */
    static String domainOf(String website) {
        if (website == null || website.isBlank()) return null;
        String host = website.trim().toLowerCase(Locale.ROOT).replaceFirst("^[a-z][a-z0-9+.-]*://", "").replaceFirst("[/?#:].*$", "")
                .replaceFirst("^www\\.", "");
        return host.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+") ? host : null;
    }

    public Credits credits() {
        int used = store.creditsUsed(month(), PROVIDER);
        return new Credits(properties.configured(), properties.monthlyCredits(), used, Math.max(0, properties.monthlyCredits() - used));
    }

    private void fetchContacts(Company company, Instant now) {
        List<HunterClient.FoundEmail> emails = hunter.domainSearch(company.domain(), properties.emailsPerCompany());
        store.recordUsage(month(), PROVIDER, emails.size());
        for (HunterClient.FoundEmail e : emails) {
            String value = ContactPointValues.normaliseEmail(e.value());
            if (!ContactPointValues.validEmail(value)) continue;
            // Provider status is evidence, not truth (AUDIENCE_PROVIDER §20): "valid" counts as likely valid.
            String status = "valid".equals(e.verificationStatus()) ? "LIKELY_VALID" : "UNVERIFIED";
            UUID point = audiences.upsertContactPoint(ContactPointValues.Kind.EMAIL, value, hasher.configured() ? hasher.hash(value) : null,
                    status, "PROVIDER_" + (e.verificationStatus() == null ? "unknown" : e.verificationStatus()).toUpperCase(Locale.ROOT));
            String name = ((e.firstName() == null ? "" : e.firstName()) + " " + (e.lastName() == null ? "" : e.lastName())).trim();
            store.linkContact(company.id(), point, name.isEmpty() ? null : name, e.position(), e.confidence(), e.verificationStatus());
        }
        store.markContactsFetched(company.id(), now);
    }

    /** Provider results rarely say how big a brand is, so a size filter keeps only brands known to be that size. */
    private List<CompanyView> views(List<Company> companies, CompanySize size) {
        return companies.stream().filter(c -> size == null || size == c.size())
                .map(c -> new CompanyView(c.id(), c.name(), c.domain(), c.industry(), c.countryCode(), c.emailsAvailable(),
                        c.contactsKnown(), c.contactsFetchedAt() != null, c.size())).toList();
    }

    private String month() {
        return YearMonth.now(clock.withZone(ZoneOffset.UTC)).toString();
    }

    private static String describe(ShowcaseIndustry industry, String country, String query) {
        String d = (industry == null ? "Any industry" : industry.name()) + (country == null ? "" : " in " + country)
                + (query == null ? "" : " · " + query);
        return d.length() > 300 ? d.substring(0, 300) : d;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
