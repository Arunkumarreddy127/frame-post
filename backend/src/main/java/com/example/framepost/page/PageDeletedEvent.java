package com.example.framepost.page;

/** Published after a page is removed so page-owned records can be cleaned up. */
public record PageDeletedEvent(String userId, String pageId) {
}
