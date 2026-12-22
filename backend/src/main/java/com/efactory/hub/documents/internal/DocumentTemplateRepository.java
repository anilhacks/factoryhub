package com.efactory.hub.documents.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DocumentTemplateRepository extends JpaRepository<DocumentTemplate, UUID> {

    Optional<DocumentTemplate> findByCode(String code);

    List<DocumentTemplate> findAllByOrderByNameAsc();
}
