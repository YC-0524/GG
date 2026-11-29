package com.group17.game.Models;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMessageRepository extends JpaRepository<GroupMessage, Long> {
    List<GroupMessage> findByGroupChatIdOrderByCreatedAtAscIdAsc(Long groupId);

    List<GroupMessage> findByGroupChatIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAscIdAsc(
            Long groupId, Instant createdAt);

    Optional<GroupMessage> findFirstByGroupChatIdOrderByCreatedAtDescIdDesc(Long groupId);

    @Query("""
            select msg.groupChat.id, count(msg) from GroupMessage msg, GroupMember mem
            where mem.groupChat.id = msg.groupChat.id and mem.user.id = :userId
              and msg.sender.id <> :userId and msg.createdAt > mem.readAt
            group by msg.groupChat.id
            """)
    List<Object[]> countUnreadByGroup(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GroupMessage msg where msg.groupChat.id = :groupId")
    void deleteAllForGroup(@Param("groupId") Long groupId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GroupMessage msg where msg.sender.id = :userId")
    void deleteAllBySender(@Param("userId")")
    void deleteAllBySender(@Param("userId") Long userId);
}
