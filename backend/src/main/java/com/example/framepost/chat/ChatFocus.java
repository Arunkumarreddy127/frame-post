package com.example.framepost.chat;

/**
 * What the agent is working on in a conversation. {@code NONE} means the user cleared it; a null focus on a
 * conversation means it was never set.
 */
public record ChatFocus(String type, String id) {

    public static final String PRODUCTION = "PRODUCTION";
    public static final String NONE = "NONE";

    public static ChatFocus production(String id) {
        return new ChatFocus(PRODUCTION, id);
    }

    public static ChatFocus none() {
        return new ChatFocus(NONE, null);
    }
}
