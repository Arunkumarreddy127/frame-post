package com.example.framepost.production;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface GenerationProvenanceRepository extends MongoRepository<GenerationProvenance, String> {
}
