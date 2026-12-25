package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.Guest;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GuestRepository extends JpaRepository<Guest, UUID> {
    List<Guest> findByInvitationIdOrderByCreatedAtAsc(UUID invitationId);

    Optional<Guest> findByInvitationIdAndToken(UUID invitationId, String token);

    boolean existsByToken(String token);

    long countByInvitationId(UUID invitationId);

    /** Ops: how many guests each of these cards has, in one query. */
    @org.springframework.data.jpa.repository.Query("select g.invitationId as invitationId, count(g) as total "
            + "from Guest g where g.invitationId in :ids group by g.invitationId")
    List<InvitationCount> countByInvitation(@org.springframework.data.repository.query.Param("ids") java.util.Collection<UUID> ids);
}
