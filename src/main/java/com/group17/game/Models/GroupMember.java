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
import jakarta.persistence.UniqueConstraint;

// One player in a group chat (US 49)
@Entity
@Table(name = "group_chat_members", uniqueConstraints = @UniqueConstraint(columnNames = {"group_id", "user_id"}))
public class GroupMember {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private GroupChat groupChat;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private Instant joinedAt = Instant.now();

    // last time this member read the chat, used for the unread badge
    @Column(nullable = false)
    private Instant readAt;

    protected GroupMember() {}

    public GroupMember(GroupChat groupChat, User user) {
        this.groupChat = groupChat;
        this.user = user;
        // messages from before they joined aren't "unread"
        this.readAt = this.joinedAt;
    }

    public void markRead(Instant when) {
        this.readAt = when;
    }

    public Long getId() {
        return id;
    }

    public GroupChat getGroupChat() {
        return groupChat;
    }

    public User getUser() {
        return user;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public Instant getReadAt() {
        return readAt;
    }
}