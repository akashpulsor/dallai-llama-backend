package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.PaymentStatus;
import com.dalai.llama.preprod.invitation.domain.entity.InvitePayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitePaymentRepository extends JpaRepository<InvitePayment, UUID> {
    /** Row lock: the browser's confirm and the background check never apply one payment twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InvitePayment p where p.id = :id")
    Optional<InvitePayment> lockById(@Param("id") UUID id);

    List<InvitePayment> findByStatusAndCreatedAtAfterOrderByCreatedAtAsc(PaymentStatus status, OffsetDateTime after);
    /** A guest signing in: their rows move to the account they signed in as. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update InvitePayment x set x.accountId = :to where x.accountId = :from")
    int moveAccount(@Param("from") UUID from, @Param("to") UUID to);
}
