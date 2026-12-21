package com.efactory.hub.iam.signin;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ChallengeRepository extends JpaRepository<SignInChallenge, UUID> {
}
