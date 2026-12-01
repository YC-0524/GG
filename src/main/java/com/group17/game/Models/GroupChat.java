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

// A group chat for a squad of matched players (US 49)
@Entity
@Table(name = "group_chats")
public class GroupChat {
    public static final int MAX_NAME_LENGTH = 50;
    // the creator plus 2-4 matches, so 3-5 people at most
    public static final int MIN_INVITED = 2;
    public static final int MAX_INVITED = 4;
    public static final int MAX_MEMBERS = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // the column is wider because some characters (like emoji) take two Java chars
    @Column(nullable = false, length = MAX_NAME_LENGTH * 2)
    private String name;

    // the only member who can add people
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "creator_id", nullable = false)
    private User creator;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected GroupChat() {}

    public GroupChat(String name, User creator) {
        this.name = name;
        this.creator = creator;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public User getCreator() {
        return creator;
    }

    public void setCreator(User creator) {
        this.creator = creator;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}