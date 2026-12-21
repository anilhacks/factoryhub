package com.efactory.hub.iam.link;

import com.efactory.hub.iam.Audience;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {

    @Query("select i from Invitation i where lower(i.email) = lower(?1) and i.status in ?2")
    List<Invitation> findByEmailAndStatusIn(String email, Collection<InvitationStatus> statuses);

    List<Invitation> findByAudienceInOrderByCreatedAtDesc(Collection<Audience> audiences);
}
