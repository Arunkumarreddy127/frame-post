package com.example.framepost.cost;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface CostCatalogEntryRepository extends MongoRepository<CostCatalogEntry, String> {

    List<CostCatalogEntry> findByCatalogKey(String catalogKey);

    Optional<CostCatalogEntry> findByCatalogKeyAndDimensionsKey(String catalogKey, String dimensionsKey);

    long countByCatalogKey(String catalogKey);
}
