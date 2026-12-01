package com.group17.game.Models;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import jakarta.persistence.*;

// US 55
@Entity
@Table(name = "sos_reports")
public class SosReport {
    // what the moderator did, stored in "outcome"
    public static final String REMOVED = "removed";
    public static final String DISMISSED = "dismissed";

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "reporter_id", nullable = false)
    private User reporter;

    // Always set: the reported post, or the post the reported reply is on
    @ManyToOne(optional = false)
    @JoinColumn(name = "post_id", nullable = false)
    private SosPost post;

    // Set when a reply was reported; null when the post itself was reported
    @ManyToOne
    @JoinColumn(name = "reply_id")
    private SosReply reply;

    @Column(nullable = false)
    private String reason;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant resolvedAt;

    private Long resolvedByUserID;

    private String outcome;

    protected SosReport() {}

    public SosReport(User reporter, SosPost post, SosReply reply, String reason, String description) {
        this.reporter = reporter;
        this.post = post;
        this.reply = reply;
        this.reason = reason;
        this.description = description;
    }

    // Marks the report as handled by a moderator
    public void resolve(Long moderatorId, String outcome) {
        this.resolvedAt = Instant.now();
        this.resolvedByUserID = moderatorId;
        this.outcome = outcome;
    }

    public boolean isResolved() {
        return resolvedAt != null;
    }

    public boolean isAboutReply() {
        return reply != null;
    }

    public Long getId() {
        return id;
    }

    public User getReporter() {
        return reporter;
    }

    public SosPost getPost() {
        return post;
    }

    public SosReply getReply() {
        return reply;
    }

    public String getReason() {
        return reason;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public Long getResolvedByUserID() {
        return resolvedByUserID;
    }

    public String getOutcome() {
        return outcome;
    }

    public String getCreatedAtLabel() {
        return DATE_FORMAT.format(createdAt);
    }
}