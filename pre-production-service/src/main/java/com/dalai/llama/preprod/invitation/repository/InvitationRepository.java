package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.Invitation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {
    List<Invitation> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    Optional<Invitation> findByHandle(String handle);

    boolean existsByHandle(String handle);

    List<Invitation> findByOrderByCreatedAtDesc(org.springframework.data.domain.Pageable page);
}
