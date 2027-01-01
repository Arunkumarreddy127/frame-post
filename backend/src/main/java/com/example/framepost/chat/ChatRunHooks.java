package com.example.framepost.chat;

import java.util.List;

/** Lets background runs react when the chat history they belong to is removed. */
public interface ChatRunHooks {

    /** These messages are being removed or replaced. */
    void historyTruncated(String conversationId, List<String> messageIds);

    void conversationDeleted(String conversationId);
}
