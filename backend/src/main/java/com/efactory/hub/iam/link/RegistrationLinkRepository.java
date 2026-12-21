package com.efactory.hub.iam.link;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RegistrationLinkRepository extends JpaRepository<RegistrationLink, UUID> {

    Optional<RegistrationLink> findByTokenHash(String tokenHash);

    @Query("""
            select l from RegistrationLink l
            where lower(l.email) = lower(?1) and l.purpose = ?2 and l.usedAt is null and l.supersededAt is null""")
    List<RegistrationLink> findOpenByEmailAndPurpose(String email, LinkPurpose purpose);

    @Query("select l from RegistrationLink l where l.invitationId = ?1 and l.usedAt is null and l.supersededAt is null")
    List<RegistrationLink> findOpenByInvitation(UUID invitationId);

    @Query("select l from RegistrationLink l where l.userId = ?1 and l.purpose = ?2 and l.usedAt is null and l.supersededAt is null")
    List<RegistrationLink> findOpenByUserAndPurpose(UUID userId, LinkPurpose purpose);

    /** Marks the link used only if nobody used it first; returns 1 on success, 0 if already used. */
    @Modifying(flushAutomatically = true)
    @Query("""
            update RegistrationLink l set l.usedAt = ?2, l.userId = coalesce(l.userId, ?3)
            where l.id = ?1 and l.usedAt is null and l.supersededAt is null and l.expiresAt > ?2""")
    int markUsed(UUID linkId, Instant now, UUID userId);
}
