package com.group17.game.Models;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

public interface SosReplyRepository extends JpaRepository<SosReply, Long> {

    // The helpful reply first, then the rest oldest first (like a conversation)
    List<SosReply> findByPostIdOrderByHelpfulDescCreatedAtAscIdAsc(Long postId);

    List<SosReply> findByPostIdAndRemovedFalseOrderByHelpfulDescCreatedAtAscIdAsc(Long postId);

    // Shown on the profile: how many of this player's answers were marked helpful
    long countByAuthorIdAndHelpfulTrueAndRemovedFalse(Long authorId);

    // Used when an admin deletes a user
    List<SosReply> findByAuthorIdAndHelpfulTrue(Long authorId);

    // Removes the replies one at a time
    @Transactional
    void deleteByAuthorId(Long authorId);

    // Replies other players left on this user's posts
    @Transactional
    void deleteByPostAuthorId(Long postAuthorId);
}
