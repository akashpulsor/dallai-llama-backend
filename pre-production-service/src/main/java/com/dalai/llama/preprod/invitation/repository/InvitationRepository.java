package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.Invitation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {
    List<Invitation> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    Optional<Invitation> findByHandle(String handle);

    boolean existsByHandle(String handle);

    List<Invitation> findByOrderByCreatedAtDesc(org.springframework.data.domain.Pageable page);
    /** A guest signing in: their rows move to the account they signed in as. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Invitation x set x.accountId = :to where x.accountId = :from")
    int moveAccount(@Param("from") UUID from, @Param("to") UUID to);
}
