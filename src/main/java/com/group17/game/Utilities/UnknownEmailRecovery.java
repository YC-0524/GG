package com.group17.game.Utilities;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import org.springframework.stereotype.Component;

/**
 * US 60: makes "Forgot password" behave the same for emails that have no
 * recoverable account as it does for real ones. It supplies believable
 * security questions and tracks failed attempts and lockouts in memory.
 */
@Component
public class UnknownEmailRecovery {
    private static final int MAX_TRACKED = 10_000;

    // random per server start, so nobody can work out the fake questions for an email
    private final String secret = HashUtil.generateRandomHash();

    private final Map<String, Entry> entries = new HashMap<>();

    private static class Entry {
        int failedAttempts;
        Instant lastFailedAt;
        Instant lockedUntil;
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    // the same email always gets the same fake questions (within one server run)
    public List<String> questionsFor(String email) {
        String hash = HashUtil.sha256Hash(secret + ":" + key(email));
        long seed = Long.parseUnsignedLong(hash.substring(0, 16), 16);

        List<String> pool = new ArrayList<>(SecurityQuestions.QUESTIONS);
        Collections.shuffle(pool, new Random(seed));
        return List.copyOf(pool.subList(0, SecurityQuestions.REQUIRED_COUNT));
    }

    // null if not locked
    public synchronized Instant lockedUntil(String email) {
        Entry entry = entries.get(key(email));
        if (entry == null || entry.lockedUntil == null || !Instant.now().isBefore(entry.lockedUntil)) {
            return null;
        }
        return entry.lockedUntil;
    }

    // records one failed attempt and returns how many are left (0 means locked)
    public synchronized int recordFailure(String email, int maxAttempts, Duration lockDuration) {
        Instant now = Instant.now();
        removeExpiredIfLarge(now, lockDuration);

        Entry entry = entries.computeIfAbsent(key(email), k -> new Entry());

        // old failures (from before the last lock period) don't count anymore
        if (entry.lastFailedAt != null && entry.lastFailedAt.isBefore(now.minus(lockDuration))) {
            entry.failedAttempts = 0;
        }

        entry.failedAttempts++;
        entry.lastFailedAt = now;

        int remaining = maxAttempts - entry.failedAttempts;
        if (remaining <= 0) {
            entry.lockedUntil = now.plus(lockDuration);
            entry.failedAttempts = 0;
            remaining = 0;
        }
        return remaining;
    }

    // stops someone filling memory by trying huge numbers of made-up emails
    private void removeExpiredIfLarge(Instant now, Duration lockDuration) {
        if (entries.size() < MAX_TRACKED) return;

        entries.values().removeIf(e ->
                (e.lockedUntil == null || !now.isBefore(e.lockedUntil))
                && (e.lastFailedAt == null || e.lastFailedAt.isBefore(now.minus(lockDuration))));
    }
}