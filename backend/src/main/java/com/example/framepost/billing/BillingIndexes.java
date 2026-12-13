package com.example.framepost.billing;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

@Component
@Profile("!migrate-content-generations & !migrate-video-generations & !migrate-storage-keys & !migrate-content-media")
public class BillingIndexes implements ApplicationRunner {
    private final MongoTemplate mongo;

    public BillingIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensure(mongo);
    }

    public static void ensure(MongoTemplate mongo) {
        mongo.indexOps(CreditLedgerEntry.class)
                .ensureIndex(new Index().on("idempotencyKey", Direction.ASC).unique().named("ledger_idempotency"));
        mongo.indexOps(CreditLedgerEntry.class)
                .ensureIndex(new Index().on("userId", Direction.ASC).on("createdAt", Direction.DESC)
                        .named("ledger_user_created"));
        mongo.indexOps(GenerationBilling.class)
                .ensureIndex(new Index().on("userId", Direction.ASC).on("startedAt", Direction.DESC)
                        .named("billing_user_started"));
        mongo.indexOps(GenerationBilling.class)
                .ensureIndex(new Index().on("creditState", Direction.ASC).on("startedAt", Direction.ASC)
                        .named("billing_state_started"));
        mongo.indexOps(ChatBilling.class)
                .ensureIndex(new Index().on("userId", Direction.ASC).on("createdAt", Direction.DESC)
                        .named("chat_billing_user_created"));
        mongo.indexOps(CreditLot.class)
                .ensureIndex(new Index().on("userId", Direction.ASC).on("expiresAt", Direction.ASC)
                        .named("lot_user_expires"));
    }
}
