package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.domain.entity.CardSong;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.CardDetail;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.CardRow;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.OwnerView;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.UploadView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.CardSongRepository;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationCount;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InviteEventRepository;
import com.dalai.llama.preprod.invitation.repository.InviteMediaRepository;
import com.dalai.llama.preprod.invitation.repository.InviteMediaRepository.KindCount;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The ops dashboard's view of the invitation studio: every card, how far it got, and every file
 * people uploaded. Read-only; counts come from grouped queries so a page of cards is a few queries. */
@Service
public class AdminCardService {

    static final int MAX_ROWS = 300;
    /** What people put on a card themselves: their photos and their song (not generated portraits or videos). */
    static final Set<MediaKind> UPLOADS = EnumSet.of(MediaKind.COUPLE, MediaKind.MEMORY, MediaKind.MUSIC);
    private static final Set<MediaKind> PHOTOS = EnumSet.of(MediaKind.COUPLE, MediaKind.MEMORY);

    private final InvitationRepository invitations;
    private final InviteAccountRepository accounts;
    private final InviteEventRepository events;
    private final InviteMediaRepository media;
    private final GuestRepository guests;
    private final CardSongRepository songs;
    private final MediaService mediaService;
    private final InvitationService invitationService;
    private final Clock clock;

    public AdminCardService(InvitationRepository invitations, InviteAccountRepository accounts, InviteEventRepository events,
                            InviteMediaRepository media, GuestRepository guests, CardSongRepository songs,
                            MediaService mediaService, InvitationService invitationService,
                            @Qualifier("invitationClock") Clock clock) {
        this.invitations = invitations;
        this.accounts = accounts;
        this.events = events;
        this.media = media;
        this.guests = guests;
        this.songs = songs;
        this.mediaService = mediaService;
        this.invitationService = invitationService;
        this.clock = clock;
    }

    /** Newest cards first; status narrows to live (PUBLISHED) or drafts, null = all. */
    @Transactional(readOnly = true)
    public List<CardRow> cards(InvitationStatus status, int limit) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<Invitation> page = invitations.findByOrderByCreatedAtDesc(PageRequest.of(0, clamp(limit))).stream()
                .filter(i -> status == null || i.effectiveStatus(now) == status)
                .toList();
        return rows(page, now);
    }

    @Transactional(readOnly = true)
    public CardDetail card(UUID id) {
        Invitation inv = invitations.findById(id).orElseThrow(() -> InvitationException.notFound("Invitation"));
        CardRow row = rows(List.of(inv), OffsetDateTime.now(clock)).get(0);
        List<UploadView> files = mediaService.list(id).stream().map(m -> upload(m, inv)).toList();
        return new CardDetail(row, InvitationService.languages(inv), inv.getBrideFamily(), inv.getGroomFamily(),
                inv.getStory(), inv.getHashtag(),
                events.findByInvitationIdOrderBySortOrderAscStartsAtAsc(id).stream().map(InvitationService::view).toList(),
                files);
    }

    /** Everything people uploaded (photos and songs), newest first; kind narrows to one. */
    @Transactional(readOnly = true)
    public List<UploadView> uploads(MediaKind kind, int limit) {
        Set<MediaKind> kinds = kind == null ? UPLOADS : EnumSet.of(kind);
        List<InviteMedia> files = media.findByKindInOrderByCreatedAtDesc(kinds, PageRequest.of(0, clamp(limit)));
        Map<UUID, Invitation> cards = byId(invitations.findAllById(files.stream().map(InviteMedia::getInvitationId).collect(Collectors.toSet())),
                Invitation::getId);
        return files.stream().map(m -> upload(m, cards.get(m.getInvitationId()))).toList();
    }

    private List<CardRow> rows(List<Invitation> page, OffsetDateTime now) {
        Set<UUID> ids = page.stream().map(Invitation::getId).collect(Collectors.toSet());
        if (ids.isEmpty()) return List.of();
        Map<UUID, InviteAccount> owners = byId(accounts.findAllById(page.stream().map(Invitation::getAccountId).collect(Collectors.toSet())),
                InviteAccount::getId);
        Map<UUID, Long> functions = totals(events.countByInvitation(ids));
        Map<UUID, Long> guestCounts = totals(guests.countByInvitation(ids));
        List<KindCount> files = media.countByKind(ids);
        Map<UUID, Integer> aiSongs = songs.findAllById(ids).stream().collect(Collectors.toMap(CardSong::getInvitationId, CardSong::getSongsMade));
        return page.stream().map(i -> new CardRow(i.getId(), i.effectiveStatus(now), i.getPlan(), i.getTemplateCode(), i.getPalette(),
                i.getBrideName(), i.getGroomName(), i.getWeddingCity(),
                i.getStatus() == InvitationStatus.PUBLISHED ? invitationService.url(i) : null,
                i.getCreatedAt(), i.getUpdatedAt(), i.getPublishedAt(),
                functions.getOrDefault(i.getId(), 0L), count(files, i.getId(), PHOTOS), count(files, i.getId(), EnumSet.of(MediaKind.MUSIC)),
                guestCounts.getOrDefault(i.getId(), 0L), aiSongs.getOrDefault(i.getId(), 0), owner(owners.get(i.getAccountId()))))
                .toList();
    }

    private UploadView upload(InviteMedia m, Invitation card) {
        return new UploadView(m.getId(), m.getInvitationId(), m.getKind(), m.getContentType(), m.getSizeBytes(),
                mediaService.url(m), m.getCreatedAt(),
                card == null ? null : card.getBrideName(), card == null ? null : card.getGroomName(),
                card == null ? null : card.effectiveStatus(OffsetDateTime.now(clock)));
    }

    private static OwnerView owner(InviteAccount a) {
        return a == null ? null : new OwnerView(a.getId(), a.isGuest(), a.getName(), a.getEmail(), a.getPhone(), a.getRelation());
    }

    static long count(List<KindCount> counts, UUID id, Set<MediaKind> kinds) {
        return counts.stream().filter(c -> c.getInvitationId().equals(id) && kinds.contains(c.getKind())).mapToLong(KindCount::getTotal).sum();
    }

    private static Map<UUID, Long> totals(List<InvitationCount> counts) {
        return counts.stream().collect(Collectors.toMap(InvitationCount::getInvitationId, InvitationCount::getTotal));
    }

    private static <T> Map<UUID, T> byId(Collection<T> rows, Function<T, UUID> id) {
        return rows.stream().collect(Collectors.toMap(id, Function.identity()));
    }

    static int clamp(int limit) {
        return Math.min(Math.max(limit, 1), MAX_ROWS);
    }
}
