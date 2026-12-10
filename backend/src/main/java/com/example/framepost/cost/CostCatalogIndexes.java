package com.example.framepost.cost;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

@Component
public class CostCatalogIndexes implements ApplicationRunner {

    private final MongoTemplate mongo;

    public CostCatalogIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        mongo.indexOps(CostCatalogEntry.class).ensureIndex(new Index()
                .on("catalogKey", Direction.ASC)
                .on("dimensionsKey", Direction.ASC)
                .unique()
                .named("cost_catalog_entry_unique"));
    }
}
