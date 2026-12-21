package com.efactory.hub.iam.signin;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface RecoveryCodeRepository extends JpaRepository<RecoveryCode, UUID> {

    List<RecoveryCode> findByUserId(UUID userId);

    @Modifying(flushAutomatically = true)
    @Query("delete from RecoveryCode c where c.userId = ?1")
    int deleteAllOfUser(UUID userId);
}
