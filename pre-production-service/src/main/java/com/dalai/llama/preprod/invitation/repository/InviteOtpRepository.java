package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InviteOtp;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InviteOtpRepository extends JpaRepository<InviteOtp, UUID> {
    Optional<InviteOtp> findFirstByEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc(String email);

    long countByEmailIgnoreCaseAndCreatedAtAfter(String email, java.time.OffsetDateTime since);
}
