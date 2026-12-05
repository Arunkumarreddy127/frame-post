package com.example.framepost.production;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface ProductionRepository extends MongoRepository<Production, String> {

    List<Production> findByUserIdAndPageIdIsNullOrderByUpdatedAtDesc(String userId);

    List<Production> findByUserIdAndPageIdOrderByUpdatedAtDesc(String userId, String pageId);

    Optional<Production> findByIdAndUserId(String id, String userId);

    List<Production> findByGenerationIdsContains(String generationId);
}
