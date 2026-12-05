package com.example.framepost.script;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

@Component
@Profile("!migrate-content-generations & !migrate-video-generations & !migrate-storage-keys & !migrate-content-media & !migrate-creation-lanes")
public class ScriptIndexes implements ApplicationRunner {

    private final MongoTemplate mongo;

    public ScriptIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        mongo.indexOps(Script.class).ensureIndex(new Index().on("creationId", Direction.ASC).unique()
                .named("creation_script_creation"));
        mongo.indexOps(ScriptVersion.class).ensureIndex(new Index().on("creationId", Direction.ASC)
                .on("number", Direction.ASC).unique().named("creation_script_version_number"));
        mongo.indexOps(ScriptMessage.class).ensureIndex(new Index().on("creationId", Direction.ASC)
                .on("createdAt", Direction.ASC).named("creation_script_message_created"));
        mongo.indexOps(AssetMeta.class).ensureIndex(new Index().on("creationId", Direction.ASC)
                .on("itemId", Direction.ASC).unique().named("creation_asset_meta_item"));
    }
}
