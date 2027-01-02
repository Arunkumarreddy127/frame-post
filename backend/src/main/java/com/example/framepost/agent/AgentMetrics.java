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
        add(name, tag, value, 1);
    }

    void add(String name, String tag, String value, double amount) {
        if (registry != null && amount > 0) {
            registry.counter(name, tag, value).increment(amount);
        }
    }
}
