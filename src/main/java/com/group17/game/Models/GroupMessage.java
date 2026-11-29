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

// A message in a group chat (US 49)
@Entity
@Table(name = "group_chat_messages")
public class GroupMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private GroupChat groupChat;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @Column(nullable = false, length = ChatMessage.MAX_LENGTH * 2)
    private String body;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected GroupMessage() {}

    public GroupMessage(GroupChat groupChat, User sender, String body) {
        this.groupChat = groupChat;
        this.sender = sender;
        this.body = body;
    }

    public Long getId() {
        return id;
    }

    public GroupChat getGroupChat() {
        return groupChat;
    }

    public User getSender() {
        return sender;
    }

    public String getBody() {
        return body;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}