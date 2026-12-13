package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InviteMediaRepository extends JpaRepository<InviteMedia, UUID> {
    List<InviteMedia> findByInvitationIdOrderByKindAscSortOrderAscCreatedAtAsc(UUID invitationId);

    long countByInvitationIdAndKindIn(UUID invitationId, java.util.Collection<MediaKind> kinds);
}
