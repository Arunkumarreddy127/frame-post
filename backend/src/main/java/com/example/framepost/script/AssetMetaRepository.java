package com.example.framepost.script;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface AssetMetaRepository extends MongoRepository<AssetMeta, String> {

    List<AssetMeta> findByCreationId(String creationId);

    Optional<AssetMeta> findByCreationIdAndItemId(String creationId, String itemId);

    void deleteByCreationId(String creationId);
}
