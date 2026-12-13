package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InviteAccountRepository extends JpaRepository<InviteAccount, UUID> {
    Optional<InviteAccount> findByEmailIgnoreCase(String email);

    Optional<InviteAccount> findByCreatorUserId(UUID creatorUserId);

    Optional<InviteAccount> findByKeycloakUserId(UUID keycloakUserId);

    /** Serialises wallet charges for one account (two tabs clicking publish at once). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from InviteAccount a where a.id = :id")
    Optional<InviteAccount> lockById(UUID id);
}
