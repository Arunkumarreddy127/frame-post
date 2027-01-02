package com.example.framepost.production;

/** Published after a production is removed so the records that belong to it can follow. */
public record ProductionDeletedEvent(String userId, String pageId, String productionId, boolean deleteAssets) {
}
