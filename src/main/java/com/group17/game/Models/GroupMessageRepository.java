package com.group17.game.Models;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMessageRepository extends JpaRepository<GroupMessage, Long> {
    // oldest to newest
    List<GroupMessage> findByGroupChatIdOrderByCreatedAtAscIdAsc(Long groupId);

    // Re-read an overlap before the client's timestamp cursor to catch rows that committed late
    // after receiving their database ids earlier than already-polled messages.
    List<GroupMessage> findByGroupChatIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAscIdAsc(
            Long groupId, java.time.Instant createdAt);

    Optional<GroupMessage> findFirstByGroupChatIdOrderByCreatedAtDescIdDesc(Long groupId);

    // messages from other members that userId hasn't read yet, grouped by group
    @Query("""
            select msg.groupChat.id, count(msg) from GroupMessage msg, GroupMember mem
            where mem.groupChat.id = msg.groupChat.id and mem.user.id = :userId
              and msg.sender.id <> :userId and msg.createdAt > mem.readAt
            group by msg.groupChat.id
            """)
    List<Object[]> countUnreadByGroup(@Param("userId") Long userId);

    // used when the last member leaves a group
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GroupMessage msg where msg.groupChat.id = :groupId")
    void deleteAllForGroup(@Param("groupId") Long groupId);

    // used when an admin deletes a user
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GroupMessage msg where msg.sender.id = :userId")
    void deleteAllBySender(@Param("userId") Long userId);
}
