package com.group17.game.Models;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupChatRepository extends JpaRepository<GroupChat, Long> {
    @Query("select g from GroupChat g join fetch g.creator where g.id = :id")
    Optional<GroupChat> findWithCreator(@Param("id") Long id);

    // Serialize membership changes so capacity checks, creator transfers, and cleanup
    // all operate on the latest state of the group.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GroupChat g where g.id = :id")
    Optional<GroupChat> findByIdForUpdate(@Param("id") Long id);
}
