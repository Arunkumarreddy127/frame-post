package com.example.framepost.script;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface ScriptRepository extends MongoRepository<Script, String> {

    Optional<Script> findByCreationId(String creationId);

    void deleteByCreationId(String creationId);
}
