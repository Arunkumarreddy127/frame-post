package com.example.framepost.billing;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Per-user credit state that is not held in lots. {@code debtCredits} is what a user owes after a generation
 * cost more than the credits reserved for it; the next grant pays it off first.
 */
@Document("credit_accounts")
public record CreditAccount(@Id String userId, long debtCredits, Instant updatedAt) {
}
