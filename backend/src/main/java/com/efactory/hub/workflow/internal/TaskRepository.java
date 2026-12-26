package com.efactory.hub.workflow.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface TaskRepository extends JpaRepository<Task, UUID> {

    @Query("select t from Task t where t.recordId = ?1 and t.status = 'OPEN'")
    List<Task> findOpenForRecord(UUID recordId);

    @Query("select t from Task t where t.status = 'OPEN' and t.permission in ?1 order by t.dueAt")
    List<Task> findOpenWithPermissionIn(Collection<String> permissions);

    @Query("""
            select t from Task t where t.status = 'DONE' and t.permission in ?1 and t.closedAt > ?2
            order by t.closedAt desc""")
    List<Task> findRecentlyDone(Collection<String> permissions, Instant since);

    @Query("""
            select t.assigneeId, count(t) from Task t where t.status = 'OPEN' and t.assigneeId in ?1
            group by t.assigneeId""")
    List<Object[]> countOpenByAssignee(Collection<UUID> assignees);

    @Query("select t from Task t where t.status = 'OPEN' and t.escalatedAt is null and t.dueAt < ?1")
    List<Task> findOverdueNotEscalated(Instant now);
}
