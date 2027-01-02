package com.example.framepost.asset;

/**
 * An asset a page or production needs, embedded in it. Its status is not stored: it follows from the
 * asset's reference images.
 *
 * @param id       stable within its page or production
 * @param assetId  null while the asset is only planned
 * @param excluded set on a production to leave out an asset it would inherit
 */
public record AssetRequirement(String id, String assetId, Asset.Type type, String role, String variantId,
        String notes, boolean excluded) {

    public enum Status { NEEDED, GENERATING, READY }
}
