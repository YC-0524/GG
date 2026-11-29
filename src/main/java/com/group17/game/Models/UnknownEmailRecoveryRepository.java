package com.group17.game.Models;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UnknownEmailRecoveryRepository extends JpaRepository<UnknownEmailRecoveryState, Long> {
    Optional<UnknownEmailRecoveryState> findByEmailHash(String emailHash);

    @Modifying
    @Transactional
    @Query("delete from UnknownEmailRecoveryState state where state.lastFailedAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
