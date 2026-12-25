package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.EventType;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.domain.entity.CardSong;
import com.dalai.llama.preprod.invitation.domain.entity.Guest;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.CardDetail;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.CardRow;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.UploadView;
import com.dalai.llama.preprod.invitation.repository.CardSongRepository;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InviteEventRepository;
import com.dalai.llama.preprod.invitation.repository.InviteMediaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** The ops Cards and Uploads tabs, on a real Postgres with the real migrations: the grouped counts
 * (functions, photos, songs, guests) land on the right card, and uploads list newest first. */
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({AdminCardService.class, AdminCardDbTest.TestConfig.class})
class AdminCardDbTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-25T03:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @TestConfiguration
    @EnableConfigurationProperties(InvitationProperties.class)
    static class TestConfig {
        @Bean(name = "invitationClock")
        Clock invitationClock() {
            return Clock.fixed(NOW.toInstant(), ZoneOffset.UTC);
        }
    }

    @MockBean private InvitationService invitationService;
    @MockBean private MediaService mediaService;
    @Autowired private AdminCardService service;
    @Autowired private InviteAccountRepository accounts;
    @Autowired private InvitationRepository invitations;
    @Autowired private InviteEventRepository events;
    @Autowired private InviteMediaRepository media;
    @Autowired private GuestRepository guests;
    @Autowired private CardSongRepository songs;

    private Invitation draft;
    private Invitation live;

    @BeforeEach
    void cards() {
        InviteAccount owner = new InviteAccount();
        owner.setEmail("guest-" + UUID.randomUUID() + "@guest.invalid");
        owner.setGuest(true);
        owner.setPhone("9876543210");
        owner.setCreatedAt(NOW);
        owner = accounts.save(owner);
        draft = invitations.save(card(owner, InvitationStatus.DRAFT, null, NOW.minusHours(2)));
        live = invitations.save(card(owner, InvitationStatus.PUBLISHED, "live-" + UUID.randomUUID().toString().substring(0, 8), NOW.minusHours(1)));
        event(live);
        event(live);
        file(draft, MediaKind.COUPLE, NOW.minusMinutes(30));
        file(draft, MediaKind.MEMORY, NOW.minusMinutes(20));
        file(draft, MediaKind.MUSIC, NOW.minusMinutes(10));
        file(draft, MediaKind.PORTRAIT, NOW.minusMinutes(5));
        guest(live);
        CardSong song = new CardSong();
        song.setInvitationId(draft.getId());
        song.setSongsMade(2);
        song.setCreatedAt(NOW);
        song.setUpdatedAt(NOW);
        songs.save(song);
        when(invitationService.url(any())).thenAnswer(a -> "https://dalaillama.in/w/" + ((Invitation) a.getArgument(0)).getHandle());
        when(mediaService.url(any())).thenAnswer(a -> "https://media/" + ((InviteMedia) a.getArgument(0)).getObjectKey());
        when(mediaService.list(any())).thenAnswer(a -> media.findByInvitationIdOrderByKindAscSortOrderAscCreatedAtAsc(a.getArgument(0)));
    }

    @Test
    void eachCardCarriesItsOwnCountsAndOnlyALiveCardHasALink() {
        List<CardRow> rows = service.cards(null, 300);

        CardRow d = row(rows, draft.getId());
        assertThat(d.status()).isEqualTo(InvitationStatus.DRAFT);
        assertThat(d.url()).isNull();
        assertThat(d.functions()).isZero();
        assertThat(d.photos()).as("couple + memory photos, not the generated portrait").isEqualTo(2);
        assertThat(d.songs()).isEqualTo(1);
        assertThat(d.aiSongsMade()).isEqualTo(2);
        assertThat(d.owner().guest()).isTrue();
        assertThat(d.owner().phone()).isEqualTo("9876543210");

        CardRow l = row(rows, live.getId());
        assertThat(l.url()).isEqualTo("https://dalaillama.in/w/" + live.getHandle());
        assertThat(l.functions()).isEqualTo(2);
        assertThat(l.guests()).isEqualTo(1);
        assertThat(l.photos()).isZero();
    }

    @Test
    void theStatusFilterKeepsOnlyLiveCards() {
        assertThat(service.cards(InvitationStatus.PUBLISHED, 300)).extracting(CardRow::id)
                .contains(live.getId()).doesNotContain(draft.getId());
    }

    @Test
    void uploadsAreThePeoplesOwnFilesNewestFirstWithTheirCard() {
        List<UploadView> mine = service.uploads(null, 300).stream().filter(u -> u.invitationId().equals(draft.getId())).toList();

        assertThat(mine).extracting(UploadView::kind).containsExactly(MediaKind.MUSIC, MediaKind.MEMORY, MediaKind.COUPLE);
        assertThat(mine.get(0).brideName()).isEqualTo("Bride");
        assertThat(mine.get(0).url()).startsWith("https://media/");
        assertThat(service.uploads(MediaKind.MUSIC, 300)).extracting(UploadView::kind).containsOnly(MediaKind.MUSIC);
    }

    @Test
    void anOpenedCardShowsItsFunctionsAndFiles() {
        CardDetail detail = service.card(live.getId());
        assertThat(detail.events()).hasSize(2);
        assertThat(service.card(draft.getId()).files()).hasSize(4);
    }

    private static CardRow row(List<CardRow> rows, UUID id) {
        return rows.stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    private static Invitation card(InviteAccount owner, InvitationStatus status, String handle, OffsetDateTime at) {
        Invitation i = new Invitation();
        i.setAccountId(owner.getId());
        i.setTemplateCode("shubh-aarambh");
        i.setLanguages("hi,en");
        i.setStatus(status);
        i.setHandle(handle);
        i.setBrideName("Bride");
        i.setGroomName("Groom");
        i.setPublishedAt(status == InvitationStatus.PUBLISHED ? at : null);
        i.setCreatedAt(at);
        i.setUpdatedAt(at);
        return i;
    }

    private void event(Invitation inv) {
        InviteEvent e = new InviteEvent();
        e.setInvitationId(inv.getId());
        e.setType(EventType.WEDDING);
        e.setTitle("Wedding");
        e.setStartsAt(NOW.plusDays(40));
        events.save(e);
    }

    private void file(Invitation inv, MediaKind kind, OffsetDateTime at) {
        InviteMedia m = new InviteMedia();
        m.setInvitationId(inv.getId());
        m.setKind(kind);
        m.setBucket("creator-assets");
        m.setObjectKey("invitation-media/" + inv.getId() + "/" + kind + "/" + UUID.randomUUID());
        m.setContentType(kind == MediaKind.MUSIC ? "audio/mpeg" : "image/jpeg");
        m.setSizeBytes(1000);
        m.setCreatedAt(at);
        media.save(m);
    }

    private void guest(Invitation inv) {
        Guest g = new Guest();
        g.setInvitationId(inv.getId());
        g.setName("Guest");
        g.setToken(UUID.randomUUID().toString().substring(0, 12));
        g.setCreatedAt(NOW);
        guests.save(g);
    }
}
