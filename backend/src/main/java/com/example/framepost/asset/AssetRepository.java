package com.example.framepost.asset;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface AssetRepository extends MongoRepository<Asset, String> {

    List<Asset> findByUserIdAndPageIdOrderByCreatedAtAsc(String userId, String pageId);

    Optional<Asset> findByIdAndUserIdAndPageId(String id, String userId, String pageId);
}
