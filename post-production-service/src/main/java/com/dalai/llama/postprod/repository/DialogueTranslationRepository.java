package com.dalai.llama.postprod.repository;

import com.dalai.llama.postprod.domain.entity.DialogueTranslation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DialogueTranslationRepository extends JpaRepository<DialogueTranslation, UUID> {

    List<DialogueTranslation> findByProjectIdAndLanguage(UUID projectId, String language);

    Optional<DialogueTranslation> findByLayerIdAndLanguage(UUID layerId, String language);
}
