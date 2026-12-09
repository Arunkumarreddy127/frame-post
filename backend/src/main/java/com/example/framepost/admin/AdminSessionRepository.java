package com.example.framepost.admin;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface AdminSessionRepository extends MongoRepository<AdminSession, String> {

    Optional<AdminSession> findByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);

    List<AdminSession> findAllByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);
}
