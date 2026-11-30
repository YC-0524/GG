package com.group17.game.Models;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_reports")
public class UserReport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "reported_user_id", nullable = false)
    private User reportedUser;

    private String reason;

    @Column(nullable = false, length = 255)
    private String description;
    
    private Instant createdAt = Instant.now();

    @Column(nullable = true)
    private Instant resolvedAt;

    @Column(nullable = true)
    private Long resolvedByUserID;

    public UserReport() {
    }

    public UserReport(User user, User reportedUser, String reason, String description) {
        this.user = user;
        this.reportedUser = reportedUser;
        this.reason = reason;
        this.description = description;
    }

    public Long getId() {
        return this.id;
    }

    public Instant getCreatedAt() {
        return this.createdAt;
    }

    public Instant getResolvedAt() {
        return this.resolvedAt;
    }

    public boolean isResolved() {
        return this.resolvedAt != null;
    }

    public User getUser() {
        return user;
    }

    public User getReportedUser() {
        return reportedUser;
    }

    public String getReason() {
        return this.reason;
    }

    public String getDescription() {
        return this.description;
    }

    public void setResolvedAt(Instant time) {
        this.resolvedAt = time;
    }

    public void setResolvedBy(Long userID) {
        this.resolvedByUserID = userID;
    }
}
