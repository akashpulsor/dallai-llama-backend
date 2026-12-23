package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.RsvpAnswer;
import com.dalai.llama.preprod.invitation.domain.entity.Guest;
import com.dalai.llama.preprod.invitation.domain.entity.GuestGroup;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.domain.entity.Rsvp;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.EventRsvpSummary;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GroupRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GuestRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GuestView;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.RsvpView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.GroupView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.GuestGroupRepository;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.invitation.repository.RsvpRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The couple's private guest list: groups tagged with events, guests with personal links, RSVPs. */
@Service
public class GuestService {

    private final GuestGroupRepository groups;
    private final GuestRepository guests;
    private final RsvpRepository rsvps;
    private final InvitationService invitations;
    private final InviteTokens tokens;
    private final InvitationProperties properties;
    private final Clock clock;

    public GuestService(GuestGroupRepository groups, GuestRepository guests, RsvpRepository rsvps,
                        InvitationService invitations, InviteTokens tokens, InvitationProperties properties,
                        @Qualifier("invitationClock") Clock clock) {
        this.groups = groups;
        this.guests = guests;
        this.rsvps = rsvps;
        this.invitations = invitations;
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
    }

    // ---- groups --------------------------------------------------------------------------------

    @Transactional
    public GroupView createGroup(UUID accountId, UUID invitationId, GroupRequest r) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        GuestGroup g = new GuestGroup();
        g.setInvitationId(inv.getId());
        g.setName(r.name().trim());
        g.setEventIds(checkedEvents(inv.getId(), r.eventIds()));
        g.setCreatedAt(OffsetDateTime.now(clock));
        return view(groups.save(g));
    }

    @Transactional
    public GroupView updateGroup(UUID accountId, UUID invitationId, UUID groupId, GroupRequest r) {
        invitations.requireEditable(accountId, invitationId);
        GuestGroup g = requireGroup(invitationId, groupId);
        g.setName(r.name().trim());
        g.setEventIds(checkedEvents(invitationId, r.eventIds()));
        return view(groups.save(g));
    }

    @Transactional
    public void deleteGroup(UUID accountId, UUID invitationId, UUID groupId) {
        invitations.requireEditable(accountId, invitationId);
        groups.delete(requireGroup(invitationId, groupId)); // guests keep existing, group_id set null by FK
    }

    private GroupView view(GuestGroup g) {
        long count = guests.findByInvitationIdOrderByCreatedAtAsc(g.getInvitationId()).stream()
                .filter(x -> g.getId().equals(x.getGroupId())).count();
        return new GroupView(g.getId(), g.getName(), g.getEventIds(), count);
    }

    private GuestGroup requireGroup(UUID invitationId, UUID groupId) {
        return groups.findById(groupId).filter(g -> g.getInvitationId().equals(invitationId))
                .orElseThrow(() -> InvitationException.notFound("Group"));
    }

    private Set<UUID> checkedEvents(UUID invitationId, Set<UUID> eventIds) {
        if (eventIds == null) return new HashSet<>();
        eventIds.forEach(id -> invitations.requireEvent(invitationId, id));
        return new HashSet<>(eventIds);
    }

    // ---- guests --------------------------------------------------------------------------------

    @Transactional
    public List<GuestView> add(UUID accountId, UUID invitationId, List<GuestRequest> requests) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        requireRoom(inv, requests.size());
        List<Guest> saved = new ArrayList<>();
        for (GuestRequest r : requests) {
            if (r.groupId() != null) requireGroup(inv.getId(), r.groupId());
            saved.add(guests.save(newGuest(inv.getId(), r.name(), r.phone(), r.email(), r.groupId(), r.partySize())));
        }
        return saved.stream().map(g -> view(inv, g, List.of())).toList();
    }

    /** CSV lines: name,phone,group,party size. Header row optional; unknown groups are created. */
    @Transactional
    public List<GuestView> importCsv(UUID accountId, UUID invitationId, String csv) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        Map<String, UUID> groupIds = new HashMap<>();
        groups.findByInvitationIdOrderByCreatedAtAsc(inv.getId()).forEach(g -> groupIds.put(g.getName().toLowerCase(), g.getId()));
        List<GuestView> out = new ArrayList<>();
        int line = 0;
        for (String raw : csv.split("\\r?\\n")) {
            line++;
            if (raw.isBlank()) continue;
            String[] cols = raw.split(",", -1);
            String name = cols[0].trim();
            if (line == 1 && name.equalsIgnoreCase("name")) continue;
            if (name.isEmpty()) throw InvitationException.badRequest("BAD_CSV", "Line " + line + " has no name");
            String phone = cols.length > 1 ? cols[1].trim() : null;
            String groupName = cols.length > 2 ? cols[2].trim() : "";
            Integer party = null;
            if (cols.length > 3 && !cols[3].isBlank()) {
                try {
                    party = Integer.parseInt(cols[3].trim());
                } catch (NumberFormatException e) {
                    throw InvitationException.badRequest("BAD_CSV", "Line " + line + ": party size must be a number");
                }
            }
            UUID groupId = groupName.isEmpty() ? null : groupIds.computeIfAbsent(groupName.toLowerCase(), k -> {
                GuestGroup g = new GuestGroup();
                g.setInvitationId(inv.getId());
                g.setName(groupName);
                g.setCreatedAt(OffsetDateTime.now(clock));
                return groups.save(g).getId();
            });
            requireRoom(inv, 1);
            out.add(view(inv, guests.save(newGuest(inv.getId(), name, phone, null, groupId, party)), List.of()));
        }
        return out;
    }

    @Transactional
    public GuestView update(UUID accountId, UUID invitationId, UUID guestId, GuestRequest r) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        Guest g = requireGuest(invitationId, guestId);
        if (r.groupId() != null) requireGroup(invitationId, r.groupId());
        g.setName(r.name().trim());
        g.setPhone(blankToNull(r.phone()));
        g.setEmail(blankToNull(r.email()));
        g.setGroupId(r.groupId());
        g.setPartySize(r.partySize() == null ? 1 : r.partySize());
        return view(inv, guests.save(g), rsvps.findByGuestIdIn(List.of(g.getId())));
    }

    @Transactional
    public void delete(UUID accountId, UUID invitationId, UUID guestId) {
        invitations.requireEditable(accountId, invitationId);
        guests.delete(requireGuest(invitationId, guestId));
    }

    @Transactional(readOnly = true)
    public List<GuestView> list(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireAccess(accountId, invitationId);
        List<Guest> all = guests.findByInvitationIdOrderByCreatedAtAsc(inv.getId());
        Map<UUID, List<Rsvp>> byGuest = rsvps.findByGuestIdIn(all.stream().map(Guest::getId).toList()).stream()
                .collect(Collectors.groupingBy(Rsvp::getGuestId));
        return all.stream().map(g -> view(inv, g, byGuest.getOrDefault(g.getId(), List.of()))).toList();
    }

    /** Per event: who said yes/no/maybe, who hasn't answered yet, and how many people are coming. */
    @Transactional(readOnly = true)
    public List<EventRsvpSummary> summary(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireAccess(accountId, invitationId);
        List<Guest> all = guests.findByInvitationIdOrderByCreatedAtAsc(inv.getId());
        Map<UUID, GuestGroup> groupById = groups.findByInvitationIdOrderByCreatedAtAsc(inv.getId()).stream()
                .collect(Collectors.toMap(GuestGroup::getId, g -> g));
        List<Rsvp> answers = rsvps.findByGuestIdIn(all.stream().map(Guest::getId).toList());
        List<EventRsvpSummary> out = new ArrayList<>();
        for (InviteEvent e : invitations.events(inv.getId())) {
            List<Guest> invited = all.stream().filter(g -> visibleTo(g, groupById, e.getId())).toList();
            Set<UUID> invitedIds = invited.stream().map(Guest::getId).collect(Collectors.toSet());
            List<Rsvp> forEvent = answers.stream().filter(a -> a.getEventId().equals(e.getId()) && invitedIds.contains(a.getGuestId())).toList();
            long yes = forEvent.stream().filter(a -> a.getAnswer() == RsvpAnswer.YES).count();
            long no = forEvent.stream().filter(a -> a.getAnswer() == RsvpAnswer.NO).count();
            long maybe = forEvent.stream().filter(a -> a.getAnswer() == RsvpAnswer.MAYBE).count();
            long heads = forEvent.stream().filter(a -> a.getAnswer() == RsvpAnswer.YES).mapToLong(Rsvp::getHeadcount).sum();
            out.add(new EventRsvpSummary(e.getId(), e.getTitle(), yes, no, maybe, invited.size() - forEvent.size(), heads));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public String exportCsv(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireAccess(accountId, invitationId);
        Map<UUID, String> eventTitle = invitations.events(inv.getId()).stream().collect(Collectors.toMap(InviteEvent::getId, InviteEvent::getTitle));
        Map<UUID, String> groupName = groups.findByInvitationIdOrderByCreatedAtAsc(inv.getId()).stream()
                .collect(Collectors.toMap(GuestGroup::getId, GuestGroup::getName));
        StringBuilder sb = new StringBuilder("name,phone,group,party_size,event,answer,headcount,food,personal_link\n");
        for (GuestView g : list(accountId, invitationId)) {
            String base = String.join(",", csv(g.name()), csv(g.phone()), csv(groupName.get(g.groupId())),
                    String.valueOf(g.partySize()));
            if (g.rsvps().isEmpty()) {
                sb.append(base).append(",,,,,").append(csv(g.personalUrl())).append('\n');
            }
            for (RsvpView r : g.rsvps()) {
                sb.append(base).append(',').append(csv(eventTitle.get(r.eventId()))).append(',').append(r.answer())
                        .append(',').append(r.headcount()).append(',').append(csv(r.food())).append(',')
                        .append(csv(g.personalUrl())).append('\n');
            }
        }
        return sb.toString();
    }

    /** A guest with no group, or in a group tagged with no events, sees every event. */
    static boolean visibleTo(Guest guest, Map<UUID, GuestGroup> groupById, UUID eventId) {
        if (guest.getGroupId() == null) return true;
        GuestGroup group = groupById.get(guest.getGroupId());
        return group == null || group.getEventIds().isEmpty() || group.getEventIds().contains(eventId);
    }

    Guest newGuest(UUID invitationId, String name, String phone, String email, UUID groupId, Integer partySize) {
        Guest g = new Guest();
        g.setInvitationId(invitationId);
        g.setName(name.trim());
        g.setPhone(blankToNull(phone));
        g.setEmail(blankToNull(email));
        g.setGroupId(groupId);
        g.setPartySize(partySize == null ? 1 : partySize);
        String token;
        do {
            token = tokens.guestToken();
        } while (guests.existsByToken(token));
        g.setToken(token);
        g.setCreatedAt(OffsetDateTime.now(clock));
        return g;
    }

    /** The couple (or their creator) sent this guest their personal link, e.g. on WhatsApp. */
    @Transactional
    public GuestView markSent(UUID accountId, UUID invitationId, UUID guestId) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        if (inv.getHandle() == null) {
            throw InvitationException.conflict("NOT_PUBLISHED", "Publish your card first, then send it");
        }
        Guest g = requireGuest(inv.getId(), guestId);
        if (g.getSentAt() == null) g.setSentAt(OffsetDateTime.now(clock));
        return view(inv, guests.save(g), rsvps.findByGuestIdIn(List.of(g.getId())));
    }

    /** A free card lists up to CardPlan.FREE_GUEST_LIMIT guests; the paid plans any number. */
    private void requireRoom(Invitation inv, int adding) {
        int limit = CardPlan.guestLimit(inv.getPlan());
        if (guests.countByInvitationId(inv.getId()) + adding > limit) {
            throw InvitationException.paymentRequired("The free card holds " + limit
                    + " guests. Choose card + guest management for any number, each with their own name on the card");
        }
    }

    private Guest requireGuest(UUID invitationId, UUID guestId) {
        return guests.findById(guestId).filter(g -> g.getInvitationId().equals(invitationId))
                .orElseThrow(() -> InvitationException.notFound("Guest"));
    }

    private GuestView view(Invitation inv, Guest g, List<Rsvp> answers) {
        // Personal cards come with guest management (GUESTS and the video plans); the free card shares one card.
        String personal = inv.getHandle() == null || inv.getPlan() == null || !inv.getPlan().personalCards() ? null
                : properties.getPublicBaseUrl() + inv.getHandle() + "?g=" + g.getToken();
        return new GuestView(g.getId(), g.getName(), g.getPhone(), g.getEmail(), g.getGroupId(), g.getPartySize(),
                personal, answers.stream().map(GuestService::view).toList(), g.getSentAt(), g.getOpenedAt());
    }

    static RsvpView view(Rsvp r) {
        return new RsvpView(r.getEventId(), r.getAnswer(), r.getHeadcount(), r.getFood(), r.getNote(), r.getUpdatedAt());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
