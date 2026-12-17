package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.WalletEntry;
import com.dalai.llama.preprod.invitation.domain.WalletEntryStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WalletEntryRepository extends JpaRepository<WalletEntry, UUID> {
    List<WalletEntry> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    Optional<WalletEntry> findByIdempotencyKey(String idempotencyKey);

    List<WalletEntry> findByStatusOrderByCreatedAtAsc(WalletEntryStatus status);

    @Query("select coalesce(sum(w.amountPaise), 0) from WalletEntry w where w.accountId = :accountId and w.status = com.dalai.llama.preprod.invitation.domain.WalletEntryStatus.POSTED")
    long balancePaise(UUID accountId);
    /** A guest signing in: their rows move to the account they signed in as. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update WalletEntry x set x.accountId = :to where x.accountId = :from")
    int moveAccount(@Param("from") UUID from, @Param("to") UUID to);
}
