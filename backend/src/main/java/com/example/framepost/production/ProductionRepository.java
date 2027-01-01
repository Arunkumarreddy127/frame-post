package com.example.framepost.production;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

public interface ProductionRepository extends MongoRepository<Production, String> {

    List<Production> findByUserIdAndPageIdIsNullOrderByUpdatedAtDesc(String userId);

    List<Production> findByUserIdAndPageIdOrderByUpdatedAtDesc(String userId, String pageId);

    Optional<Production> findByIdAndUserId(String id, String userId);

    List<Production> findByGenerationIdsContains(String generationId);

    /** Atomically appends a generation; returns 0 when it is already a member. */
    @Query("{ '_id': ?0, 'generationIds': { '$ne': ?1 } }")
    @Update("{ '$push': { 'generationIds': ?1 }, '$set': { 'updatedAt': ?2 } }")
    long appendGeneration(String id, String generationId, Instant now);

    /** Atomically removes a generation; returns 0 when it is not a member. */
    @Query("{ '_id': ?0, 'generationIds': ?1 }")
    @Update("{ '$pull': { 'generationIds': ?1 }, '$set': { 'updatedAt': ?2 } }")
    long dropGeneration(String id, String generationId, Instant now);
}
