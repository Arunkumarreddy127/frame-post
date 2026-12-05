package com.example.framepost.production;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

@Component
@Profile("!migrate-content-generations & !migrate-video-generations & !migrate-storage-keys & !migrate-content-media & !migrate-creation-lanes")
public class ProductionIndexes implements ApplicationRunner {

    private final MongoTemplate mongo;

    public ProductionIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        mongo.indexOps(Production.class).ensureIndex(new Index()
                .on("userId", Direction.ASC)
                .on("pageId", Direction.ASC)
                .on("updatedAt", Direction.DESC)
                .named("production_scope_updated"));

        mongo.indexOps(Production.class).ensureIndex(new Index()
                .on("generationIds", Direction.ASC)
                .sparse()
                .named("production_generation_ids"));
    }
}
