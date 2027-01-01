package com.example.framepost.agent;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Counters for runs, approvals and paid calls. Tags never carry user content. */
@Component
public class AgentMetrics {

    private final MeterRegistry registry;

    public AgentMetrics(ObjectProvider<MeterRegistry> registry) {
        this.registry = registry.getIfAvailable();
    }

    void count(String name, String tag, String value) {
        if (registry != null) {
            registry.counter(name, tag, value).increment();
        }
    }
}
