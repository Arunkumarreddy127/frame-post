package com.example.framepost.homepage;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface HomepageSettingsRepository extends MongoRepository<HomepageSettingsDocument, String> {
}
