package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.GuestGroup;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.CreateInvitationRequest;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.EventRequest;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.EventView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.GroupView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationSummaryView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.UpdateInvitationRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.GuestGroupRepository;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteEventRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationMemberRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.domain.entity.InvitationMember;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.dto.MemberDtos.MemberView;
import java.util.Comparator;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** An invitation's content: template choice, couple, families, events. Every method checks the
 * invitation belongs to the signed-in account; a stranger's id reads as 404, not 403. */
@Service
public class InvitationService {

    private final InvitationRepository invitations;
    private final InviteEventRepository events;
    private final GuestGroupRepository groups;
    private final GuestRepository guests;
    private final TemplateService templates;
    private final MediaService media;
    private final InvitationProperties properties;
    private final Clock clock;
    private final InvitationMemberRepository members;
    private final InviteAccountRepository accounts;

    public InvitationService(InvitationRepository invitations, InviteEventRepository events, GuestGroupRepository groups,
                             GuestRepository guests, TemplateService templates, MediaService media,
                             InvitationProperties properties, @Qualifier("invitationClock") Clock clock,
                             InvitationMemberRepository members, InviteAccountRepository accounts) {
        this.invitations = invitations;
        this.events = events;
        this.groups = groups;
        this.guests = guests;
        this.templates = templates;
        this.media = media;
        this.properties = properties;
        this.clock = clock;
        this.members = members;
        this.accounts = accounts;
    }

    @Transactional
    public InvitationView create(UUID accountId, CreateInvitationRequest request) {
        templates.requireLive(request.templateCode(), TemplateKind.INVITATION);
        OffsetDateTime now = OffsetDateTime.now(clock);
        Invitation inv = new Invitation();
        inv.setAccountId(accountId);
        inv.setTemplateCode(request.templateCode());
        inv.setPalette(request.palette());
        inv.setLanguages(joinLanguages(request.languages()));
        inv.setStatus(InvitationStatus.DRAFT);
        inv.setCreatedAt(now);
        inv.setUpdatedAt(now);
        return view(invitations.save(inv));
    }

    @Transactional(readOnly = true)
    public List<InvitationSummaryView> list(UUID accountId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<UUID> helping = members.findByAccountId(accountId).stream().map(InvitationMember::getInvitationId).toList();
        return Stream.concat(invitations.findByAccountIdOrderByCreatedAtDesc(accountId).stream(),
                        invitations.findAllById(helping).stream())
                .sorted(Comparator.comparing(Invitation::getCreatedAt).reversed())
                .map(i -> new InvitationSummaryView(i.getId(), i.effectiveStatus(now), i.getHandle(), url(i),
                        i.getTemplateCode(), i.getBrideName(), i.getGroomName(), i.getExpiresAt(), i.getUpdatedAt(),
                        i.getAccountId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Invitation requireAccess(UUID accountId, UUID invitationId) {
        return invitations.findById(invitationId)
                .filter(i -> i.getAccountId().equals(accountId) || members.existsByInvitationIdAndAccountId(i.getId(), accountId))
                .orElseThrow(() -> InvitationException.notFound("Invitation"));
    }

    /** The couple: the only one who publishes, pays, manages helpers or deletes. */
    @Transactional(readOnly = true)
    public Invitation requireOwner(UUID accountId, UUID invitationId) {
        Invitation inv = requireAccess(accountId, invitationId);
        if (!inv.getAccountId().equals(accountId)) {
            throw InvitationException.conflict("OWNER_ONLY", "Only the couple who owns this invitation can do that");
        }
        return inv;
    }

    /** Owned and still editable (a taken-down invitation is frozen). */
    @Transactional(readOnly = true)
    public Invitation requireEditable(UUID accountId, UUID invitationId) {
        Invitation inv = requireAccess(accountId, invitationId);
        if (inv.getStatus() == InvitationStatus.TAKEN_DOWN) {
            throw InvitationException.conflict("TAKEN_DOWN", "This invitation was taken down and can't be changed");
        }
        return inv;
    }

    @Transactional(readOnly = true)
    public InvitationView get(UUID accountId, UUID invitationId) {
        return view(requireAccess(accountId, invitationId));
    }

    @Transactional
    public InvitationView update(UUID accountId, UUID invitationId, UpdateInvitationRequest r) {
        Invitation inv = requireEditable(accountId, invitationId);
        if (r.templateCode() != null) {
            templates.requireLive(r.templateCode(), TemplateKind.INVITATION);
            inv.setTemplateCode(r.templateCode());
        }
        if (r.palette() != null) inv.setPalette(r.palette());
        if (r.languages() != null) inv.setLanguages(joinLanguages(r.languages()));
        if (r.brideName() != null) inv.setBrideName(r.brideName().trim());
        if (r.groomName() != null) inv.setGroomName(r.groomName().trim());
        if (r.brideFamily() != null) inv.setBrideFamily(r.brideFamily());
        if (r.groomFamily() != null) inv.setGroomFamily(r.groomFamily());
        if (r.story() != null) inv.setStory(r.story());
        if (r.hashtag() != null) inv.setHashtag(r.hashtag().replace("#", "").trim());
        if (r.weddingCity() != null) inv.setWeddingCity(r.weddingCity().trim());
        if (r.coverMediaId() != null) {
            media.require(inv.getId(), r.coverMediaId());
            inv.setCoverMediaId(r.coverMediaId());
        }
        if (r.design() != null) inv.setDesign(design(r.design()));
        inv.setUpdatedAt(OffsetDateTime.now(clock));
        return view(invitations.save(inv));
    }

    @Transactional
    public void deleteDraft(UUID accountId, UUID invitationId) {
        Invitation inv = requireOwner(accountId, invitationId);
        if (inv.getStatus() != InvitationStatus.DRAFT) {
            throw InvitationException.conflict("NOT_DRAFT", "Only a draft can be deleted; a published link stays until it ends");
        }
        media.list(inv.getId()).forEach(m -> media.delete(inv.getId(), m.getId()));
        invitations.delete(inv);
    }

    // ---- events --------------------------------------------------------------------------------

    @Transactional
    public EventView addEvent(UUID accountId, UUID invitationId, EventRequest r) {
        Invitation inv = requireEditable(accountId, invitationId);
        InviteEvent e = new InviteEvent();
        e.setInvitationId(inv.getId());
        // A new function goes to the end of the couple's running order, unless they placed it.
        e.setSortOrder(events(inv.getId()).stream().mapToInt(InviteEvent::getSortOrder).max().orElse(-1) + 1);
        apply(e, r);
        return view(events.save(e));
    }

    @Transactional
    public EventView updateEvent(UUID accountId, UUID invitationId, UUID eventId, EventRequest r) {
        requireEditable(accountId, invitationId);
        InviteEvent e = requireEvent(invitationId, eventId);
        apply(e, r);
        return view(events.save(e));
    }

    /** The couple's running order: the functions in the order given (each one, once). Functions not
     * listed keep their place after the listed ones. */
    @Transactional
    public List<EventView> reorderEvents(UUID accountId, UUID invitationId, List<UUID> eventIds) {
        requireEditable(accountId, invitationId);
        List<InviteEvent> all = events(invitationId);
        if (eventIds.size() != new java.util.HashSet<>(eventIds).size()) {
            throw InvitationException.badRequest("BAD_ORDER", "Each function can appear once");
        }
        int i = 0;
        for (UUID id : eventIds) requireEvent(invitationId, id).setSortOrder(i++);
        for (InviteEvent e : all) if (!eventIds.contains(e.getId())) e.setSortOrder(i++);
        events.saveAll(all);
        return events(invitationId).stream().map(InvitationService::view).toList();
    }

    @Transactional
    public void deleteEvent(UUID accountId, UUID invitationId, UUID eventId) {
        requireEditable(accountId, invitationId);
        InviteEvent e = requireEvent(invitationId, eventId);
        groups.findByInvitationIdOrderByCreatedAtAsc(invitationId).forEach(g -> g.getEventIds().remove(eventId));
        events.delete(e);
    }

    @Transactional(readOnly = true)
    public List<InviteEvent> events(UUID invitationId) {
        return events.findByInvitationIdOrderBySortOrderAscStartsAtAsc(invitationId);
    }

    InviteEvent requireEvent(UUID invitationId, UUID eventId) {
        return events.findById(eventId)
                .filter(e -> e.getInvitationId().equals(invitationId))
                .orElseThrow(() -> InvitationException.notFound("Event"));
    }

    private void apply(InviteEvent e, EventRequest r) {
        if (r.endsAt() != null && r.endsAt().isBefore(r.startsAt())) {
            throw InvitationException.badRequest("BAD_TIME", "An event can't end before it starts");
        }
        e.setType(r.type());
        e.setTitle(r.title().trim());
        e.setStartsAt(r.startsAt());
        e.setEndsAt(r.endsAt());
        e.setVenueName(r.venueName());
        e.setVenueAddress(r.venueAddress());
        e.setMapUrl(safeUrl(r.mapUrl()));
        e.setDressCode(r.dressCode());
        e.setNote(r.note());
        if (r.sortOrder() != null) e.setSortOrder(r.sortOrder());
    }

    /** Only http(s) links reach a guest's browser (no javascript: URLs). */
    private static String safeUrl(String url) {
        if (url == null || url.isBlank()) return null;
        String u = url.trim();
        if (!u.startsWith("https://") && !u.startsWith("http://")) {
            throw InvitationException.badRequest("BAD_URL", "The map link must start with https://");
        }
        return u;
    }

    // ---- views ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public InvitationView view(Invitation inv) {
        List<GuestGroup> groupList = groups.findByInvitationIdOrderByCreatedAtAsc(inv.getId());
        Map<UUID, Long> perGroup = guests.findByInvitationIdOrderByCreatedAtAsc(inv.getId()).stream()
                .filter(g -> g.getGroupId() != null)
                .collect(Collectors.groupingBy(g -> g.getGroupId(), Collectors.counting()));
        long guestCount = guests.findByInvitationIdOrderByCreatedAtAsc(inv.getId()).size();
        return new InvitationView(inv.getId(), inv.effectiveStatus(OffsetDateTime.now(clock)), inv.getHandle(), url(inv),
                inv.getTemplateCode(), inv.getPalette(), languages(inv), inv.getBrideName(), inv.getGroomName(),
                inv.getBrideFamily(), inv.getGroomFamily(), inv.getStory(), inv.getHashtag(), inv.getWeddingCity(),
                inv.getCoverMediaId(), inv.getPublishedAt(), inv.getExpiresAt(),
                events(inv.getId()).stream().map(InvitationService::view).toList(),
                groupList.stream().map(g -> new GroupView(g.getId(), g.getName(), g.getEventIds(), perGroup.getOrDefault(g.getId(), 0L))).toList(),
                guestCount,
                media.list(inv.getId()).stream().map(media::view).toList(),
                inv.getAccountId(), memberViews(inv), designOf(inv), inv.getPlan());
    }

    private static final int MAX_DESIGN_CHARS = 20_000;
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    /** The composed look is free-form JSON for the page renderer; only its shape and size are checked. */
    static String design(com.fasterxml.jackson.databind.JsonNode design) {
        if (design.isNull()) return null;
        if (!design.isObject()) throw InvitationException.badRequest("BAD_DESIGN", "design must be an object");
        String json = design.toString();
        if (json.length() > MAX_DESIGN_CHARS) throw InvitationException.badRequest("BAD_DESIGN", "design is too large");
        return json;
    }

    static com.fasterxml.jackson.databind.JsonNode designOf(Invitation inv) {
        if (inv.getDesign() == null) return null;
        try {
            return JSON.readTree(inv.getDesign());
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            return null; // only ever written from a validated JsonNode
        }
    }

    private List<MemberView> memberViews(Invitation inv) {
        List<InvitationMember> list = members.findByInvitationIdOrderByCreatedAtAsc(inv.getId());
        Map<UUID, InviteAccount> byId = accounts.findAllById(
                        Stream.concat(Stream.of(inv.getAccountId()), list.stream().map(InvitationMember::getAccountId)).toList())
                .stream().collect(Collectors.toMap(InviteAccount::getId, Function.identity()));
        return Stream.concat(Stream.of(memberView(byId.get(inv.getAccountId()), "OWNER")),
                        list.stream().map(m -> memberView(byId.get(m.getAccountId()), m.getRole().name())))
                .filter(java.util.Objects::nonNull).toList();
    }

    private static MemberView memberView(InviteAccount a, String role) {
        return a == null ? null : new MemberView(a.getId(), a.getEmail(), a.getName(), role);
    }

    public String url(Invitation inv) {
        return inv.getHandle() == null ? null : properties.getPublicBaseUrl() + inv.getHandle();
    }

    static List<String> languages(Invitation inv) {
        return Arrays.stream(inv.getLanguages().split(",")).filter(s -> !s.isBlank()).toList();
    }

    static EventView view(InviteEvent e) {
        return new EventView(e.getId(), e.getType(), e.getTitle(), e.getStartsAt(), e.getEndsAt(), e.getVenueName(),
                e.getVenueAddress(), e.getMapUrl(), e.getDressCode(), e.getNote(), e.getSortOrder());
    }

    private static String joinLanguages(List<String> languages) {
        if (languages == null || languages.isEmpty()) return "en";
        return languages.stream().map(Function.identity()).distinct().collect(Collectors.joining(","));
    }
}
