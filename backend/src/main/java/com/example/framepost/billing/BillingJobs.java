package com.example.framepost.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.framepost.generation.ContentGenerationRepository;

@Component
@Profile("!migrate-content-generations & !migrate-video-generations & !migrate-storage-keys & !migrate-content-media & !migrate-generation-billing")
public class BillingJobs {
    private static final Logger log = LoggerFactory.getLogger(BillingJobs.class);

    private final CreditService credits;
    private final GenerationBillingService billing;
    private final ContentGenerationRepository generations;
    private final SubscriptionService subscriptions;

    public BillingJobs(CreditService credits, GenerationBillingService billing,
            ContentGenerationRepository generations, SubscriptionService subscriptions) {
        this.credits = credits;
        this.billing = billing;
        this.generations = generations;
        this.subscriptions = subscriptions;
    }

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
    public void expireLots() {
        run("expire credit lots", credits::expireDueLots);
    }

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT2M")
    public void reconcileReservations() {
        run("reconcile stuck reservations", () -> billing.reconcileStuck(generations));
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT3M")
    public void processRenewals() {
        run("process subscription renewals", subscriptions::processRenewals);
    }

    private void run(String name, java.util.function.IntSupplier job) {
        try {
            int count = job.getAsInt();
            if (count > 0) {
                log.info("Billing job '{}' processed {} records", name, count);
            }
        } catch (RuntimeException exception) {
            log.warn("Billing job '{}' failed", name, exception);
        }
    }
}
