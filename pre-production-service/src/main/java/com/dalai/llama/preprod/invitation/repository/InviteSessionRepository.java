package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InviteSession;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InviteSessionRepository extends JpaRepository<InviteSession, String> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from InviteSession s where s.accountId = :accountId")
    int deleteByAccount(@Param("accountId") java.util.UUID accountId);
}
