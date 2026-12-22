package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SkillTagRepository extends JpaRepository<SkillTag, UUID> {

    List<SkillTag> findAllByOrderBySortOrderAscNameAsc();

    Optional<SkillTag> findByCode(String code);
}
