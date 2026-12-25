package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InviteEventRepository extends JpaRepository<InviteEvent, UUID> {
    List<InviteEvent> findByInvitationIdOrderBySortOrderAscStartsAtAsc(UUID invitationId);

    /** Ops: how many functions each of these cards has, in one query. */
    @org.springframework.data.jpa.repository.Query("select e.invitationId as invitationId, count(e) as total "
            + "from InviteEvent e where e.invitationId in :ids group by e.invitationId")
    List<InvitationCount> countByInvitation(@org.springframework.data.repository.query.Param("ids") java.util.Collection<UUID> ids);
}
