package com.group17.game.Utilities;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.group17.game.Models.UnknownEmailRecoveryRepository;
import com.group17.game.Models.UnknownEmailRecoveryState;

/**
 * Keeps unknown-email recovery behavior stable across application restarts.
 * Only a hash of the normalized email is persisted; old attempt records are
 * deleted after the recovery window expires.
 */
@Component
public class UnknownEmailRecovery {
    private final UnknownEmailRecoveryRepository repository;

    public UnknownEmailRecovery(UnknownEmailRecoveryRepository repository) {
        this.repository = repository;
    }

    private static String key(String email) {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        return HashUtil.sha256Hash(normalized);
    }

    // Deterministic from the normalized email, so questions survive restarts.
    public List<String> questionsFor(String email) {
        String hash = key(email);
        long seed = Long.parseUnsignedLong(hash.substring(0, 16), 16);

        List<String> pool = new ArrayList<>(SecurityQuestions.QUESTIONS);
        Collections.shuffle(pool, new Random(seed));
        return List.copyOf(pool.subList(0, SecurityQuestions.REQUIRED_COUNT));
    }

    // null if not locked
    @Transactional(readOnly = true)
    public Instant lockedUntil(String email) {
        return repository.findByEmailHash(key(email))
                .map(UnknownEmailRecoveryState::getLockedUntil)
                .filter(until -> until != null && Instant.now().isBefore(until))
                .orElse(null);
    }

    // records one failed attempt and returns how many are left (0 means locked)
    @Transactional
    public int recordFailure(String email, int maxAttempts, Duration lockDuration) {
        Instant now = Instant.now();
        repository.deleteExpiredBefore(now.minus(lockDuration));

        String emailHash = key(email);
        UnknownEmailRecoveryState entry = repository.findByEmailHash(emailHash)
                .orElseGet(() -> new UnknownEmailRecoveryState(emailHash));

        // old failures (from before the last lock period) don't count anymore
        if (entry.getLastFailedAt() != null && entry.getLastFailedAt().isBefore(now.minus(lockDuration))) {
            entry.setFailedAttempts(0);
        }

        entry.setFailedAttempts(entry.getFailedAttempts() + 1);
        entry.setLastFailedAt(now);

        int remaining = maxAttempts - entry.getFailedAttempts();
        if (remaining <= 0) {
            entry.setLockedUntil(now.plus(lockDuration));
            entry.setFailedAttempts(0);
            remaining = 0;
        }

        repository.save(entry);
        return remaining;
    }
}
