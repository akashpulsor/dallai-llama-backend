package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.Rsvp;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RsvpRepository extends JpaRepository<Rsvp, UUID> {
    List<Rsvp> findByGuestIdIn(java.util.Collection<UUID> guestIds);

    Optional<Rsvp> findByGuestIdAndEventId(UUID guestId, UUID eventId);
}
