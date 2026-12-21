package com.efactory.hub.iam.account;

import com.efactory.hub.iam.Audience;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    @Query("select u from UserAccount u where lower(u.email) = lower(?1)")
    Optional<UserAccount> findByEmail(String email);

    @Query("select count(u) > 0 from UserAccount u where lower(u.email) = lower(?1)")
    boolean existsByEmail(String email);

    List<UserAccount> findByAudienceOrderByDisplayName(Audience audience);

    @Query("""
            select count(u) from UserAccount u join u.roles r
            where r.roleCode = ?1 and u.status <> com.efactory.hub.iam.account.AccountStatus.DEACTIVATED""")
    long countActiveHolders(String roleCode);
}
