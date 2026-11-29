package com.group17.game.DTOs;

import java.util.List;

// Read-only data the group chat pages need (US 49)
public final class GroupViews {
    private GroupViews() {}

    // a row in the group chat list
    public record GroupSummary(
            long groupId,
            String name,
            int memberCount,
            long unreadCount,
            String lastMessage) {
    }

    public record GroupMemberView(
            long userId,
            String username,
            String avatar,
            String initial,
            boolean isCreator,
            boolean isMe) {
    }

    // one of the player's matches, shown as a checkbox when starting a group or adding people
    public record MatchOption(long userId, String username, String avatar, String initial) {
    }

    public record GroupMessageView(
            long id,
            boolean mine,
            String senderName,
            String body,
            String sentAt,
            String sentAtIso) {
    }

    public record GroupChatView(
            long groupId,
            String name,
            boolean isCreator,
            List<GroupMemberView> members,
            List<GroupMessageView> messages,
            // only filled in for the creator while the group still has room
            List<MatchOption> addOptions) {
    }
}