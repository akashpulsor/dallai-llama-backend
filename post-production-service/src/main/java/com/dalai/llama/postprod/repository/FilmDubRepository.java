package com.dalai.llama.postprod.repository;

import com.dalai.llama.postprod.domain.entity.FilmRenderStatus;
import com.dalai.llama.postprod.domain.entity.FilmDub;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FilmDubRepository extends JpaRepository<FilmDub, UUID> {

    List<FilmDub> findByTenantIdAndProjectIdOrderByCreatedAtDesc(UUID tenantId, UUID projectId);

    List<FilmDub> findByProjectIdAndStatusOrderByCreatedAtDesc(UUID projectId, FilmRenderStatus status);

    Optional<FilmDub> findByDubIdAndTenantId(UUID dubId, UUID tenantId);
}
