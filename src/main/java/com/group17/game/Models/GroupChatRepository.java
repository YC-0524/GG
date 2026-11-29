package com.group17.game.Models;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupChatRepository extends JpaRepository<GroupChat, Long> {
    @Query("select g from GroupChat g join fetch g.creator where g.id = :id")
    Optional<GroupChat> findWithCreator(@Param("id") Long id);
}