package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.domain.RsvpAnswer;
import com.dalai.llama.preprod.invitation.domain.entity.Guest;
import com.dalai.llama.preprod.invitation.domain.entity.GuestGroup;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.domain.entity.Rsvp;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.RsvpRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.RsvpResult;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.MediaView;
import com.dalai.llama.preprod.invitation.dto.PublicDtos.PublicGuestView;
import com.dalai.llama.preprod.invitation.dto.PublicDtos.PublicInvitationView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.GuestGroupRepository;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.RsvpRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** What guests see at dalaillama.in/w/&lt;handle&gt; and how they RSVP. A personal link (?g=token)
 * shows only that guest's events and their earlier answers. */
@Service
public class PublicInvitationService {

    private static final EnumSet<MediaKind> GALLERY = EnumSet.of(MediaKind.COUPLE, MediaKind.MEMORY, MediaKind.PORTRAIT);

    private final InvitationRepository invitations;
    private final InvitationService invitationService;
    private final GuestRepository guests;
    private final GuestGroupRepository groups;
    private final RsvpRepository rsvps;
    private final GuestService guestService;
    private final MediaService media;
    private final TemplateService templates;
    private final Clock clock;

    public PublicInvitationService(InvitationRepository invitations, InvitationService invitationService,
                                   GuestRepository guests, GuestGroupRepository groups, RsvpRepository rsvps,
                                   GuestService guestService, MediaService media, TemplateService templates,
                                   @Qualifier("invitationClock") Clock clock) {
        this.invitations = invitations;
        this.invitationService = invitationService;
        this.guests = guests;
        this.groups = groups;
        this.rsvps = rsvps;
        this.guestService = guestService;
        this.media = media;
        this.templates = templates;
        this.clock = clock;
    }

    @Transactional
    public PublicInvitationView view(String handle, String guestToken) {
        Invitation inv = requireLive(handle);
        Optional<Guest> guest = findGuest(inv, guestToken);
        guest.filter(g -> g.getOpenedAt() == null).ifPresent(g -> { // first time they opened their card
            g.setOpenedAt(OffsetDateTime.now(clock));
            guests.save(g);
        });
        return build(inv, guest);
    }

    /** The card for its video recording (CardVideoService checked the link): drafts too, no guest. */
    @Transactional(readOnly = true)
    public PublicInvitationView forRecording(Invitation inv) {
        return build(inv, Optional.empty());
    }

    private PublicInvitationView build(Invitation inv, Optional<Guest> guest) {
        Map<UUID, GuestGroup> groupById = groupsOf(inv);
        List<InviteEvent> visible = invitationService.events(inv.getId()).stream()
                .filter(e -> guest.map(g -> GuestService.visibleTo(g, groupById, e.getId())).orElse(true))
                .toList();
        List<InviteMedia> all = media.list(inv.getId());
        MediaView cover = all.stream().filter(m -> m.getId().equals(inv.getCoverMediaId())).findFirst()
                .or(() -> all.stream().filter(m -> m.getKind() == MediaKind.COUPLE).findFirst())
                .map(media::view).orElse(null);
        PublicGuestView guestView = guest.map(g -> new PublicGuestView(g.getName(), g.getPartySize(),
                rsvps.findByGuestIdIn(List.of(g.getId())).stream().map(GuestService::view).toList())).orElse(null);
        return new PublicInvitationView(inv.getHandle(), inv.effectiveStatus(OffsetDateTime.now(clock)),
                templates.view(inv.getTemplateCode()), inv.getPalette(), InvitationService.languages(inv),
                inv.getBrideName(), inv.getGroomName(), inv.getBrideFamily(), inv.getGroomFamily(), inv.getStory(),
                inv.getHashtag(), inv.getWeddingCity(), cover,
                all.stream().filter(m -> GALLERY.contains(m.getKind())).map(media::view).toList(),
                visible.stream().map(InvitationService::view).toList(), guestView, inv.getExpiresAt(),
                InvitationService.designOf(inv),
                all.stream().filter(m -> m.getKind() == MediaKind.MUSIC).findFirst().map(media::view).orElse(null),
                all.stream().filter(m -> m.getKind() == MediaKind.VIDEO).reduce((a, b) -> b).map(media::view).orElse(null),
                inv.getPlan());
    }

    @Transactional
    public RsvpResult rsvp(String handle, RsvpRequest r) {
        Invitation inv = requireLive(handle);
        Guest guest = findGuest(inv, r.guestToken()).orElseGet(() -> walkIn(inv, r));
        InviteEvent event = invitationService.requireEvent(inv.getId(), r.eventId());
        if (!GuestService.visibleTo(guest, groupsOf(inv), event.getId())) {
            throw InvitationException.notFound("Event");
        }
        Rsvp rsvp = rsvps.findByGuestIdAndEventId(guest.getId(), event.getId()).orElseGet(Rsvp::new);
        rsvp.setGuestId(guest.getId());
        rsvp.setEventId(event.getId());
        rsvp.setAnswer(r.answer());
        int defaultHeads = r.answer() == RsvpAnswer.NO ? 0 : guest.getPartySize();
        rsvp.setHeadcount(r.headcount() == null ? defaultHeads : r.headcount());
        rsvp.setFood(r.food());
        rsvp.setNote(r.note());
        rsvp.setUpdatedAt(OffsetDateTime.now(clock));
        return new RsvpResult(guest.getToken(), GuestService.view(rsvps.save(rsvp)));
    }

    /** A guest who opened the shared link (no personal token): add them to the list. */
    private Guest walkIn(Invitation inv, RsvpRequest r) {
        if (r.name() == null || r.name().isBlank() || r.phone() == null || r.phone().isBlank()) {
            throw InvitationException.badRequest("WHO_ARE_YOU", "Tell us your name and phone number to RSVP");
        }
        return guests.save(guestService.newGuest(inv.getId(), r.name(), r.phone(), null, null, 1));
    }

    private Invitation requireLive(String handle) {
        Invitation inv = invitations.findByHandle(handle == null ? "" : handle.toLowerCase())
                .orElseThrow(() -> InvitationException.notFound("Invitation"));
        InvitationStatus status = inv.effectiveStatus(OffsetDateTime.now(clock));
        if (status == InvitationStatus.TAKEN_DOWN) throw InvitationException.gone("This invitation has been removed");
        if (status == InvitationStatus.ENDED) throw InvitationException.gone("This invitation has ended. Thank you for being part of it.");
        if (status != InvitationStatus.PUBLISHED) throw InvitationException.notFound("Invitation");
        return inv;
    }

    /** Personal cards come with guest management (GUESTS and the video plans); on a free card everyone sees the shared card. */
    private Optional<Guest> findGuest(Invitation inv, String token) {
        if (token == null || token.isBlank() || inv.getPlan() == null || !inv.getPlan().personalCards()) return Optional.empty();
        return guests.findByInvitationIdAndToken(inv.getId(), token);
    }

    private Map<UUID, GuestGroup> groupsOf(Invitation inv) {
        return groups.findByInvitationIdOrderByCreatedAtAsc(inv.getId()).stream()
                .collect(Collectors.toMap(GuestGroup::getId, g -> g));
    }
}
