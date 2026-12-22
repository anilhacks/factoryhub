package com.efactory.hub.documents.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DocumentTemplateVersionRepository extends JpaRepository<DocumentTemplateVersion, UUID> {

    Optional<DocumentTemplateVersion> findByTemplateIdAndNumber(UUID templateId, int number);

    List<DocumentTemplateVersion> findByTemplateIdOrderByNumberDesc(UUID templateId);
}
