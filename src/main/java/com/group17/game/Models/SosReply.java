package com.group17.game.Models;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import jakarta.persistence.*;

// A player's answer to an SOS (US 53). The post's author can mark one reply as helpful.
@Entity
@Table(name = "sos_replies")
public class SosReply {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "post_id", nullable = false)
    private SosPost post;

    @ManyToOne(optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(nullable = false, length = 500)
    private String text;

    @Column(nullable = false)
    private boolean helpful = false;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false, columnDefinition = "boolean not null default false")
    private boolean removed = false;

    protected SosReply() {}

    public SosReply(SosPost post, User author, String text) {
        this.post = post;
        this.author = author;
        this.text = text;
    }

    public Long getId() {
        return id;
    }

    public SosPost getPost() {
        return post;
    }

    public User getAuthor() {
        return author;
    }

    public String getText() {
        return text;
    }

    public boolean isHelpful() {
        return helpful;
    }

    public void setHelpful(boolean helpful) {
        this.helpful = helpful;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isRemoved() {
        return removed;
    }

    public void setRemoved(boolean removed) {
        this.removed = removed;
    }

    public String getCreatedAtLabel() {
        return DATE_FORMAT.format(createdAt);
    }
}
