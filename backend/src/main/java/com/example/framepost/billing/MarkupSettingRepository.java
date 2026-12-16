package com.example.framepost.billing;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface MarkupSettingRepository extends MongoRepository<MarkupSetting, String> {
    Optional<MarkupSetting> findById(String id);
}
