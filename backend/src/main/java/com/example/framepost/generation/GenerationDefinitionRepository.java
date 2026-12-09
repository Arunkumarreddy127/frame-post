package com.example.framepost.generation;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface GenerationDefinitionRepository extends MongoRepository<GenerationDefinitionDocument, String> {

    Optional<GenerationDefinitionDocument> findByKey(String key);

    List<GenerationDefinitionDocument> findByProviderAndEnabledTrueOrderByKeyAsc(String provider);

    List<GenerationDefinitionDocument> findAllByOrderByKeyAsc();
}
