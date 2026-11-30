package com.group17.game.Models;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserReportRepository extends JpaRepository<UserReport, Long> {
    // Reports that are finished
    List<UserReport> findByResolvedAtIsNotNullOrderByCreatedAtDesc();

    // Unresolved reports
    List<UserReport> findByResolvedAtIsNullOrderByCreatedAtDesc();

    @Query("SELECT r FROM UserReport r JOIN FETCH r.user JOIN FETCH r.reportedUser " +
            "WHERE r.resolvedAt IS NULL ORDER BY r.createdAt DESC")
    List<UserReport> findUnresolvedWithUsers();

    void deleteByReportedUser_Id(Long reportedUserId);

    void deleteByUser_Id(Long userId);

    Optional<UserReport> findByUser_IdAndReportedUser_Id(Long userId, Long reportedUserId);
}
