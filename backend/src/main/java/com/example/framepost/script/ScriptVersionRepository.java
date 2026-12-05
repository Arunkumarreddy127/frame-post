package com.example.framepost.script;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface ScriptVersionRepository extends MongoRepository<ScriptVersion, String> {

    List<ScriptVersion> findByCreationIdOrderByNumberDesc(String creationId);

    Optional<ScriptVersion> findFirstByCreationIdOrderByNumberDesc(String creationId);

    Optional<ScriptVersion> findByCreationIdAndNumber(String creationId, int number);

    void deleteByCreationId(String creationId);
}
