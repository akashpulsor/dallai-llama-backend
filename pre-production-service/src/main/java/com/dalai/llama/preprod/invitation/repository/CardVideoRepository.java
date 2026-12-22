package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.CardVideo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CardVideoRepository extends JpaRepository<CardVideo, UUID> {
    Optional<CardVideo> findByPreviewTokenHashOrRenderTokenHash(String previewTokenHash, String renderTokenHash);
}
