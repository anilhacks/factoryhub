package com.efactory.hub.workflow.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface TaskAssignmentRuleRepository extends JpaRepository<TaskAssignmentRule, UUID> {

    List<TaskAssignmentRule> findAllByOrderByPatternAsc();

    List<TaskAssignmentRule> findByActiveTrueOrderByCreatedAtAsc();

    Optional<TaskAssignmentRule> findByPattern(String pattern);
}
