package com.dalai.llama.tenant.leadmanagement.audience.provider;

import com.dalai.llama.tenant.leadmanagement.audience.AudienceDtos.LeadView;
import com.dalai.llama.tenant.leadmanagement.audience.AudienceService;
import com.dalai.llama.tenant.leadmanagement.audience.AudienceStore;
import com.dalai.llama.tenant.leadmanagement.outreach.OutreachProperties;
import com.dalai.llama.tenant.leadmanagement.outreach.RecipientHasher;
import com.dalai.llama.tenant.showcase.MutableClock;
import com.dalai.llama.tenant.showcase.ShowcaseDbTestSupport;
import com.dalai.llama.tenant.showcase.config.ShowcaseProperties;
import com.dalai.llama.tenant.showcase.domain.ShowcaseIndustry;
import com.dalai.llama.tenant.showcase.service.CreatorProfileService;
import com.dalai.llama.tenant.showcase.service.HandlePolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Rule 42 on a real Postgres with Hunter.io stubbed: a search reaches the provider once and is then
 * served from the shared directory; a company's emails are looked up once (credits) and reused by
 * every creator; the monthly credit cap stops lookups but never cached results. */
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=true", "outreach.hash-pepper=pepper",
        "audience-provider.hunter.api-key=test-key", "audience-provider.hunter.monthly-credits=5",
        "audience-provider.hunter.emails-per-company=2"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BrandSearchService.class, BrandSearchStore.class, com.dalai.llama.tenant.leadmanagement.audience.LeadImportService.class, BrandDirectoryImportService.class, HunterClient.class, ApolloClient.class, AudienceStore.class, AudienceService.class,
        RecipientHasher.class, CreatorProfileService.class, HandlePolicy.class, BrandSearchDbTest.TestConfig.class})
class BrandSearchDbTest extends ShowcaseDbTestSupport {

    private static final Instant NOW = Instant.parse("2026-10-11T10:00:00Z");
    private static final HttpServer HUNTER = stub();
    private static final AtomicInteger DISCOVERS = new AtomicInteger();
    private static final AtomicInteger DOMAIN_SEARCHES = new AtomicInteger();
    private static final List<String> DISCOVER_BODIES = new CopyOnWriteArrayList<>();
    private static final List<String> API_KEYS = new CopyOnWriteArrayList<>();

    @DynamicPropertySource
    static void stubUrl(DynamicPropertyRegistry registry) {
        registry.add("audience-provider.hunter.base-url", () -> "http://localhost:" + HUNTER.getAddress().getPort() + "/v2");
    }

    @TestConfiguration
    @EnableConfigurationProperties({HunterProperties.class, ApolloProperties.class, OutreachProperties.class, ShowcaseProperties.class})
    static class TestConfig {
        @Bean
        MutableClock clock() {
            return new MutableClock(NOW);
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Autowired private BrandSearchService brands;
    @Autowired private com.dalai.llama.tenant.leadmanagement.audience.LeadImportService imports;
    @Autowired private BrandDirectoryImportService directoryImport;
    @Autowired private AudienceService audienceService;
    @Autowired private CreatorProfileService profileService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;

    private UUID riya;
    private UUID arjun;

    @BeforeEach
    void seed() {
        clock.set(NOW);
        wipe(jdbc);
        riya = tenant(jdbc, "Riya");
        arjun = tenant(jdbc, "Arjun");
        profileService.ensureProfile(riya, "Riya");
        profileService.ensureProfile(arjun, "Arjun");
        DISCOVERS.set(0);
        FAIL_DISCOVER.set(false);
        DOMAIN_SEARCHES.set(0);
        DISCOVER_BODIES.clear();
        API_KEYS.clear();
    }

    @AfterAll
    static void stop() {
        HUNTER.stop(0);
    }

    @Test
    void aSearchReachesHunterOnceThenEveryoneGetsTheSharedDirectory() {
        BrandSearchService.SearchResult first = brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "in", "tea"));
        assertThat(first.fromDirectory()).isFalse();
        assertThat(first.companies()).extracting(BrandSearchService.CompanyView::domain).containsExactly("hearthfoods.example", "chaico.example");
        assertThat(DISCOVER_BODIES.get(0)).contains("\"query\":\"tea\"", "\"Food and Beverage Services\"", "\"country\":\"IN\"");
        assertThat(API_KEYS).containsOnly("test-key");

        BrandSearchService.SearchResult again = brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", "  Tea "));
        assertThat(again.fromDirectory()).isTrue();
        assertThat(again.companies()).hasSize(2);
        assertThat(DISCOVERS.get()).isEqualTo(1);

        clock.set(NOW.plus(Duration.ofDays(31)));
        brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", "tea"));
        assertThat(DISCOVERS.get()).isEqualTo(2);
    }

    @Test
    void anyIndustrySearchesHunterWithoutAnIndustryFilter() {
        BrandSearchService.SearchResult result = brands.search(new BrandSearchService.SearchRequest(null, "US", null));
        assertThat(result.companies()).hasSize(2);
        assertThat(DISCOVER_BODIES.get(0)).contains("\"country\":\"US\"").doesNotContain("industry");
        assertThatThrownBy(() -> brands.search(new BrandSearchService.SearchRequest(null, null, " ")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void opsUploadedContactsComeFirst_withTheirEmails_andAProviderOutageNeverFailsTheSearch() {
        BrandDirectoryImportService.ImportReport report = directoryImport.importCsv((
                "name,designation,company,email,phone,industry,website,country\n"
                + "Meera Shah,Brand Head,Tea Leaf Co,meera@tealeaf.example,+91 98765 43210,FOOD_BEVERAGE,https://www.tealeaf.example,India\n"
                + "No Domain,,Someone,someone@gmail.com,,FOOD_BEVERAGE,,IN\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(report.companies()).isEqualTo(1);
        assertThat(report.contacts()).isEqualTo(2);
        assertThat(report.rejected()).isEqualTo(1);
        assertThat(report.companiesWithoutEmail()).isZero();

        FAIL_DISCOVER.set(true);
        BrandSearchService.SearchResult result = brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", null));
        assertThat(result.notice()).contains("unavailable");
        assertThat(result.companies()).extracting(BrandSearchService.CompanyView::domain).containsExactly("tealeaf.example");
        assertThat(result.companies().get(0).contactsKnown()).isEqualTo(2);

        UUID list = audienceService.create(riya, "Tea").id();
        BrandSearchService.AddResult added = brands.addToAudience(riya, list, new BrandSearchService.AddRequest(List.of(result.companies().get(0).id())));
        assertThat(added.contactsAdded()).isEqualTo(2);
        assertThat(DOMAIN_SEARCHES.get()).as("known contacts need no lookup").isZero();
        LeadView lead = audienceService.leads(riya, list, null, 0).leads().get(0);
        assertThat(lead.name()).isEqualTo("Meera Shah");
        assertThat(lead.designation()).isEqualTo("Brand Head");
        assertThat(lead.reachable()).isTrue();

        // Once the provider is back, its brands follow the directory's.
        FAIL_DISCOVER.set(false);
        assertThat(brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", "tea")).companies())
                .extracting(BrandSearchService.CompanyView::domain).startsWith("tealeaf.example");
    }

    @Test
    void brandsWithoutAnEmailAreListedAndTheSizeFilterKeepsOnlyKnownSizes() {
        BrandDirectoryImportService.ImportReport report = directoryImport.importCsv((
                "company,email,industry,website,country,size\n"
                + "Tea Leaf Co,meera@tealeaf.example,FOOD_BEVERAGE,https://tealeaf.example,IN,Small\n"
                + "Chai Point,,FOOD_BEVERAGE,https://chaipoint.example,IN,51-200\n"
                + "No Website,,FOOD_BEVERAGE,,IN,Small\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(report.companies()).isEqualTo(2);
        assertThat(report.companiesWithoutEmail()).isEqualTo(1);
        assertThat(report.rejected()).as("no website and no email: no way to know the brand").isEqualTo(1);

        FAIL_DISCOVER.set(true);
        List<BrandSearchService.CompanyView> all = brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", null)).companies();
        BrandSearchService.CompanyView chai = all.stream().filter(c -> c.domain().equals("chaipoint.example")).findFirst().orElseThrow();
        assertThat(chai.contactsKnown()).as("shown as email not available").isZero();
        assertThat(chai.size()).isEqualTo(com.dalai.llama.tenant.leadmanagement.audience.CompanySize.MEDIUM);

        BrandSearchService.SearchRequest searchBySize = new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", null,
                com.dalai.llama.tenant.leadmanagement.audience.CompanySize.SMALL);
        assertThat(brands.search(searchBySize).companies()).extracting(BrandSearchService.CompanyView::domain).containsExactly("tealeaf.example");
        FAIL_DISCOVER.set(false);
    }

    @Test
    void opsAddOneBrandWithoutAnEmail_thenItsFounderWhenFound() {
        var noContact = directoryImport.addBrand(new BrandDirectoryImportService.AddBrandRequest("Kesar Kitchen", "kesarkitchen.example", null, null,
                null, null, ShowcaseIndustry.FOOD_BEVERAGE, "India", com.dalai.llama.tenant.leadmanagement.audience.CompanySize.SMALL, "Pickles"));
        assertThat(noContact.domain()).isEqualTo("kesarkitchen.example");
        assertThat(noContact.contacts()).isZero();
        assertThat(jdbc.queryForObject("SELECT category FROM lead_company WHERE domain = 'kesarkitchen.example'", String.class)).isEqualTo("Pickles");

        FAIL_DISCOVER.set(true);
        BrandSearchService.CompanyView listed = brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", null))
                .companies().stream().filter(c -> c.domain().equals("kesarkitchen.example")).findFirst().orElseThrow();
        assertThat(listed.contactsKnown()).as("shown as email not available").isZero();
        FAIL_DISCOVER.set(false);

        // The founder's email turns up later: added to the same brand, not a second one.
        var founder = directoryImport.addBrand(new BrandDirectoryImportService.AddBrandRequest("Kesar Kitchen", "https://www.kesarkitchen.example",
                "Anita Rao", "Founder", "anita@kesarkitchen.example", "+91 98765 43210", null, null, null, null));
        assertThat(founder.companyId()).isEqualTo(noContact.companyId());
        assertThat(founder.contacts()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM lead_company WHERE domain = 'kesarkitchen.example'", Integer.class)).isEqualTo(1);

        assertThatThrownBy(() -> directoryImport.addBrand(new BrandDirectoryImportService.AddBrandRequest("Nowhere", null, null, null,
                "someone@gmail.com", null, null, null, null, null))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findMissingEmails_looksUpEachLeadsWebsiteOnce_andSaysWhyTheRestWereSkipped() {
        UUID list = audienceService.create(riya, "Uploaded").id();
        imports.importCsv(riya, list, "brands.csv", ("company,website,email\n"
                + "Hearth Foods,https://www.HearthFoods.example/about,\n"
                + "No Site Co,,\n"
                + "Has Mail,https://hasmail.example,owner@hasmail.example\n").getBytes(StandardCharsets.UTF_8));

        BrandSearchService.FindEmailsResult first = brands.findEmails(riya, list);
        assertThat(first.configured()).isTrue();
        assertThat(first.checked()).as("the lead that already has an email isn't looked up").isEqualTo(2);
        assertThat(first.found()).isEqualTo(1);
        assertThat(first.noWebsite()).isEqualTo(1);
        assertThat(first.notFound()).isZero();
        assertThat(DOMAIN_SEARCHES.get()).isEqualTo(1);
        LeadView hearth = audienceService.leads(riya, list, "Hearth", 0).leads().get(0);
        assertThat(hearth.reachable()).isTrue();
        assertThat(hearth.name()).as("blank name filled from the best contact").isEqualTo("Asha Rao");
        assertThat(hearth.emails()).extracting(e -> e.value()).contains("asha@hearthfoods.example");

        BrandSearchService.FindEmailsResult again = brands.findEmails(riya, list);
        assertThat(again.checked()).isEqualTo(1);
        assertThat(again.found()).isZero();
        assertThat(DOMAIN_SEARCHES.get()).isEqualTo(1);

        assertThatThrownBy(() -> brands.findEmails(arjun, list)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findMissingEmails_outOfCreditsSearchesNothing() {
        UUID list = audienceService.create(riya, "Uploaded").id();
        imports.importCsv(riya, list, "brands.csv", "company,website\nChai Co,chaico.example\nTea,https://tea.example\n".getBytes(StandardCharsets.UTF_8));
        jdbc.update("INSERT INTO lead_provider_usage (usage_month, provider, credits_used, calls) VALUES ('2026-10', 'HUNTER', 4, 2)");

        BrandSearchService.FindEmailsResult result = brands.findEmails(riya, list);
        // "chaico.example" without https:// isn't kept as a website by the CSV import, so it has nothing to search by.
        assertThat(result.noWebsite()).isEqualTo(1);
        assertThat(result.outOfCredits()).isEqualTo(1);
        assertThat(DOMAIN_SEARCHES.get()).isZero();
    }

    @Test
    void domainOfReadsTheHostFromAnyWebsiteForm() {
        assertThat(BrandSearchService.domainOf("https://www.Hearth-Foods.in/about?x=1")).isEqualTo("hearth-foods.in");
        assertThat(BrandSearchService.domainOf("http://shop.brand.co.uk:8080")).isEqualTo("shop.brand.co.uk");
        assertThat(BrandSearchService.domainOf("brand.in")).isEqualTo("brand.in");
        assertThat(BrandSearchService.domainOf("not a site")).isNull();
        assertThat(BrandSearchService.domainOf("localhost")).isNull();
        assertThat(BrandSearchService.domainOf(null)).isNull();
    }

    private static final java.util.concurrent.atomic.AtomicBoolean FAIL_DISCOVER = new java.util.concurrent.atomic.AtomicBoolean();

    @Test
    void emailsAreLookedUpOnceAndReusedByTheNextCreator() {
        UUID riyaList = audienceService.create(riya, "Tea brands").id();
        UUID arjunList = audienceService.create(arjun, "Food").id();
        List<UUID> ids = brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, "IN", "tea")).companies().stream()
                .map(BrandSearchService.CompanyView::id).toList();

        BrandSearchService.AddResult riyaAdd = brands.addToAudience(riya, riyaList, new BrandSearchService.AddRequest(List.of(ids.get(0))));
        assertThat(riyaAdd.companiesAdded()).isEqualTo(1);
        assertThat(riyaAdd.contactsAdded()).isEqualTo(2);
        assertThat(riyaAdd.credits().usedThisMonth()).isEqualTo(2);
        LeadView lead = audienceService.leads(riya, riyaList, null, 0).leads().get(0);
        assertThat(lead.company()).isEqualTo("Hearth Foods");
        assertThat(lead.name()).isEqualTo("Asha Rao");
        assertThat(lead.designation()).isEqualTo("Marketing Head");
        // Hunter verified Asha's address, so (rule 25) only the validated one shows; Ravi's is kept behind it.
        assertThat(lead.emails()).singleElement().satisfies(e -> {
            assertThat(e.value()).isEqualTo("asha@hearthfoods.example");
            assertThat(e.status()).isEqualTo("LIKELY_VALID");
        });

        BrandSearchService.AddResult arjunAdd = brands.addToAudience(arjun, arjunList, new BrandSearchService.AddRequest(List.of(ids.get(0))));
        assertThat(arjunAdd.contactsAdded()).isEqualTo(2);
        assertThat(DOMAIN_SEARCHES.get()).isEqualTo(1);
        assertThat(arjunAdd.credits().usedThisMonth()).isEqualTo(2);
        // Each creator gets their own private lead.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM lead_creator_lead", Integer.class)).isEqualTo(2);
    }

    @Test
    void theMonthlyCreditCapStopsNewLookupsButNotCachedOnes() {
        UUID list = audienceService.create(riya, "All").id();
        List<UUID> ids = brands.search(new BrandSearchService.SearchRequest(ShowcaseIndustry.FOOD_BEVERAGE, null, null)).companies().stream()
                .map(BrandSearchService.CompanyView::id).toList();
        jdbc.update("INSERT INTO lead_provider_usage (usage_month, provider, credits_used, calls) VALUES ('2026-10', 'HUNTER', 4, 2)");

        BrandSearchService.AddResult result = brands.addToAudience(riya, list, new BrandSearchService.AddRequest(ids));
        // Out of lookups: the companies still join, without an email, for the creator to fill in.
        assertThat(result.companiesAdded()).isEqualTo(2);
        assertThat(result.companiesWithoutContacts()).isEqualTo(2);
        assertThat(result.skippedNoCredits()).isZero();
        assertThat(DOMAIN_SEARCHES.get()).isZero();
    }

    private static HttpServer stub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/v2/discover", e -> {
                API_KEYS.add(e.getRequestHeaders().getFirst("X-API-KEY"));
                DISCOVER_BODIES.add(new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                DISCOVERS.incrementAndGet();
                if (FAIL_DISCOVER.get()) {
                    byte[] err = "{\"errors\":[{\"details\":\"boom\"}]}".getBytes(StandardCharsets.UTF_8);
                    e.sendResponseHeaders(500, err.length);
                    try (OutputStream out = e.getResponseBody()) { out.write(err); }
                    e.close();
                    return;
                }
                reply(e, "{\"data\":[{\"domain\":\"hearthfoods.example\",\"organization\":\"Hearth Foods\",\"emails_count\":{\"total\":12}},"
                        + "{\"domain\":\"chaico.example\",\"organization\":\"Chai Co\",\"emails_count\":{\"total\":3}}],\"meta\":{\"results\":2}}");
            });
            server.createContext("/v2/domain-search", e -> {
                DOMAIN_SEARCHES.incrementAndGet();
                reply(e, "{\"data\":{\"domain\":\"hearthfoods.example\",\"emails\":["
                        + "{\"value\":\"Asha@HearthFoods.example\",\"type\":\"personal\",\"confidence\":96,\"first_name\":\"Asha\",\"last_name\":\"Rao\","
                        + "\"position\":\"Marketing Head\",\"verification\":{\"status\":\"valid\"}},"
                        + "{\"value\":\"ravi@hearthfoods.example\",\"type\":\"personal\",\"confidence\":80,\"first_name\":\"Ravi\",\"last_name\":null,"
                        + "\"position\":null,\"verification\":{\"status\":\"accept_all\"}}]}}");
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void reply(HttpExchange e, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().add("Content-Type", "application/json");
        e.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = e.getResponseBody()) { out.write(bytes); }
        e.close();
    }
}
