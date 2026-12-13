package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.GuestGroup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GuestGroupRepository extends JpaRepository<GuestGroup, UUID> {
    List<GuestGroup> findByInvitationIdOrderByCreatedAtAsc(UUID invitationId);
}
