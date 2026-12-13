package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InvitationMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitationMemberRepository extends JpaRepository<InvitationMember, UUID> {
    List<InvitationMember> findByInvitationIdOrderByCreatedAtAsc(UUID invitationId);

    List<InvitationMember> findByAccountId(UUID accountId);

    boolean existsByInvitationIdAndAccountId(UUID invitationId, UUID accountId);

    Optional<InvitationMember> findByInvitationIdAndAccountId(UUID invitationId, UUID accountId);
}
