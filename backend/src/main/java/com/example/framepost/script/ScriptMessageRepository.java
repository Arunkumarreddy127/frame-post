package com.example.framepost.script;

import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface ScriptMessageRepository extends MongoRepository<ScriptMessage, String> {

    List<ScriptMessage> findByCreationIdOrderByCreatedAtAsc(String creationId);

    void deleteByCreationId(String creationId);
}
