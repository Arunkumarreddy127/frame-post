package com.example.framepost.agent.context;

import com.example.framepost.agent.AgentRun;
import com.example.framepost.auth.User;
import com.example.framepost.page.Page;

/** @param page the run's page, already checked against the user; null outside any page */
public record ContextRequest(User user, AgentRun run, Page page) {
}
