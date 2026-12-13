package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InviteEventRepository extends JpaRepository<InviteEvent, UUID> {
    List<InviteEvent> findByInvitationIdOrderBySortOrderAscStartsAtAsc(UUID invitationId);
}
