package com.group17.game.Models;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {
    // oldest member first, so the longest-standing member is easy to find
    @Query("""
            select m from GroupMember m join fetch m.user
            where m.groupChat.id = :groupId order by m.joinedAt asc, m.id asc
            """)
    List<GroupMember> findMembers(@Param("groupId") Long groupId);

    Optional<GroupMember> findByGroupChatIdAndUserId(Long groupId, Long userId);

    // every group this player is in, newest first
    @Query("""
            select m from GroupMember m join fetch m.groupChat g join fetch g.creator
            where m.user.id = :userId order by g.createdAt desc, g.id desc
            """)
    List<GroupMember> findForUser(@Param("userId") Long userId);
}