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

    /** Ops: everything uploaded, newest first (photos and songs). */
    List<InviteMedia> findByKindInOrderByCreatedAtDesc(java.util.Collection<MediaKind> kinds, org.springframework.data.domain.Pageable page);

    /** Ops: how many files of each kind each of these cards holds, in one query. */
    @org.springframework.data.jpa.repository.Query("select m.invitationId as invitationId, m.kind as kind, count(m) as total "
            + "from InviteMedia m where m.invitationId in :ids group by m.invitationId, m.kind")
    List<KindCount> countByKind(@org.springframework.data.repository.query.Param("ids") java.util.Collection<UUID> ids);

    interface KindCount {
        UUID getInvitationId();
        MediaKind getKind();
        long getTotal();
    }
}
