package com.dalai.llama.postprod.repository;

import com.dalai.llama.postprod.domain.entity.SectionEdit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SectionEditRepository extends JpaRepository<SectionEdit, UUID> {

    Optional<SectionEdit> findByEditIdAndTenantId(UUID editId, UUID tenantId);
}
