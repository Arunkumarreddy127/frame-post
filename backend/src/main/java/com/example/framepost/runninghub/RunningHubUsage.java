package com.example.framepost.runninghub;

import java.time.Instant;

/** Billing usage returned by RunningHub for a completed task. */
public record RunningHubUsage(
        String consumeMoney,
        String consumeCoins,
        String taskCostTime,
        String thirdPartyConsumeMoney,
        Instant fetchedAt
) {
}
