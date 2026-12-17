package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InvitationMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitationMemberRepository extends JpaRepository<InvitationMember, UUID> {
    List<InvitationMember> findByInvitationIdOrderByCreatedAtAsc(UUID invitationId);

    List<InvitationMember> findByAccountId(UUID accountId);

    boolean existsByInvitationIdAndAccountId(UUID invitationId, UUID accountId);

    Optional<InvitationMember> findByInvitationIdAndAccountId(UUID invitationId, UUID accountId);
    /** A guest signing in: their rows move to the account they signed in as. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update InvitationMember x set x.accountId = :to where x.accountId = :from")
    int moveAccount(@Param("from") UUID from, @Param("to") UUID to);
}
