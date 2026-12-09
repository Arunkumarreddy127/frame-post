package com.example.framepost.admin;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface RuntimeConfigurationRepository extends MongoRepository<RuntimeConfiguration, String> {

    Optional<RuntimeConfiguration> findByKey(String key);
}
