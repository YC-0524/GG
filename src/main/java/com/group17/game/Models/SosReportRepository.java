package com.group17.game.Models;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

public interface SosReportRepository extends JpaRepository<SosReport, Long> {

    // The moderator queue: reports nobody has handled yet, newest first
    List<SosReport> findByResolvedAtIsNullOrderByCreatedAtDesc();

    // One report per player per post or reply
    boolean existsByReporterIdAndPostIdAndReplyIsNull(Long reporterId, Long postId);

    boolean existsByReporterIdAndReplyId(Long reporterId, Long replyId);

    // Open reports about the same post or reply, so one moderator action handles them all
    List<SosReport> findByPostIdAndReplyIsNullAndResolvedAtIsNull(Long postId);

    List<SosReport> findByReplyIdAndResolvedAtIsNull(Long replyId);

    // Used when an admin deletes a user; these must go before the user's replies and posts
    @Transactional
    void deleteByReporterId(Long reporterId);

    @Transactional
    void deleteByPostAuthorId(Long postAuthorId);

    @Transactional
    void deleteByReplyAuthorId(Long replyAuthorId);
}