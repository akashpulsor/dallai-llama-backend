package com.dalai.llama.preprod.repository;

import com.dalai.llama.preprod.domain.entity.SceneLook;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SceneLookRepository extends JpaRepository<SceneLook, UUID> {

    List<SceneLook> findByProjectId(UUID projectId);
}
