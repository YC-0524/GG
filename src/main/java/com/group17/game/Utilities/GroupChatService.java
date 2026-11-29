package com.group17.game.Utilities;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.persistence.LockModeType;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.group17.game.DTOs.GroupViews.GroupChatView;
import com.group17.game.DTOs.GroupViews.GroupMemberView;
import com.group17.game.DTOs.GroupViews.GroupMessageView;
import com.group17.game.DTOs.GroupViews.GroupSummary;
import com.group17.game.DTOs.GroupViews.MatchOption;
import com.group17.game.Models.ChatMessage;
import com.group17.game.Models.GroupChat;
import com.group17.game.Models.GroupChatRepository;
import com.group17.game.Models.GroupMember;
import com.group17.game.Models.GroupMemberRepository;
import com.group17.game.Models.GroupMessage;
import com.group17.game.Models.GroupMessageRepository;
import com.group17.game.Models.PlayerMatch;
import com.group17.game.Models.PlayerMatchRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;

// Group chats for squads of matched players (US 49)
@Service
public class GroupChatService {
    public static final String GROUP_UNAVAILABLE = "That group chat is no longer available.";
    public static final String NAME_REQUIRED = "Give your group chat a name.";
    public static final String NAME_TOO_LONG = "Group names can be up to " + GroupChat.MAX_NAME_LENGTH + " characters.";
    public static final String PICK_COUNT = "Pick " + GroupChat.MIN_INVITED + " to " + GroupChat.MAX_INVITED
            + " of your matches.";
    public static final String PICK_SOMEONE = "Pick at least one match to add.";
    public static final String ONLY_MATCHES = "You can only add players you're matched with.";
    public static final String ONLY_CREATOR = "Only the person who started the group can add people.";
    public static final String GROUP_FULL = "A group chat can have up to " + GroupChat.MAX_MEMBERS + " people.";
    public static final String ALREADY_IN = "That player is already in the group.";
    private static final int PREVIEW_LENGTH = 60;

    private final GroupChatRepository groups;
    private final GroupMemberRepository members;
    private final GroupMessageRepository messages;
    private final PlayerMatchRepository matches;
    private final UserRepository users;

    public GroupChatService(GroupChatRepository groups, GroupMemberRepository members,
            GroupMessageRepository messages, PlayerMatchRepository matches, UserRepository users) {
        this.groups = groups;
        this.members = members;
        this.messages = messages;
        this.matches = matches;
        this.users = users;
    }

    // The player's active matches, for the "pick who to add" checkboxes
    @Transactional(readOnly = true)
    public List<MatchOption> matchOptions(long userId) {
        return toOptions(activeMatchUsers(userId).values());
    }

    // Starts a group with 2-4 of the creator's matches. Throws IllegalArgumentException with a message for the player.
    @Transactional
    public long create(long userId, String rawName, List<Long> invitedIds) {
        String name = rawName == null ? "" : rawName.strip();
        if (name.isEmpty()) {
            throw new IllegalArgumentException(NAME_REQUIRED);
        }
        if (name.codePointCount(0, name.length()) > GroupChat.MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(NAME_TOO_LONG);
        }

        Set<Long> wanted = distinct(invitedIds);
        if (wanted.size() < GroupChat.MIN_INVITED || wanted.size() > GroupChat.MAX_INVITED) {
            throw new IllegalArgumentException(PICK_COUNT);
        }

        Map<Long, User> mine = activeMatchUsers(userId);
        for (Long id : wanted) {
            if (!mine.containsKey(id)) {
                throw new IllegalArgumentException(ONLY_MATCHES);
            }
        }

        User creator = users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        GroupChat group = groups.save(new GroupChat(name, creator));
        members.save(new GroupMember(group, creator));
        for (Long id : wanted) {
            members.save(new GroupMember(group, mine.get(id)));
        }
        return group.getId();
    }

    // The player's groups, most recent activity first
    @Transactional(readOnly = true)
    public List<GroupSummary> myGroups(long userId) {
        Map<Long, Long> unread = unreadByGroup(userId);
        List<GroupSummary> rows = new ArrayList<>();
        Map<Long, Instant> lastActivity = new HashMap<>();

        for (GroupMember mine : members.findForUser(userId)) {
            GroupChat group = mine.getGroupChat();
            Optional<GroupMessage> last = messages.findFirstByGroupChatIdOrderByCreatedAtDescIdDesc(group.getId());
            lastActivity.put(group.getId(), last.map(GroupMessage::getCreatedAt).orElse(group.getCreatedAt()));

            rows.add(new GroupSummary(
                    group.getId(),
                    group.getName(),
                    members.findMembers(group.getId()).size(),
                    unread.getOrDefault(group.getId(), 0L),
                    last.map(message -> preview(message, userId)).orElse(null)));
        }

        rows.sort(Comparator.comparing((GroupSummary row) -> lastActivity.get(row.groupId())).reversed());
        return rows;
    }

    // Opens the chat and marks it as read. 404 if the player isn't in the group.
    @Transactional
    public GroupChatView openGroup(long groupId, long userId) {
        GroupMember me = requireMember(groupId, userId);
        GroupChat group = me.getGroupChat();
        me.markRead(Instant.now());

        List<GroupMember> all = members.findMembers(groupId);
        long creatorId = group.getCreator().getId();

        List<GroupMemberView> memberViews = all.stream()
                .map(m -> new GroupMemberView(
                        m.getUser().getId(),
                        m.getUser().getUsername(),
                        MatchService.safeAvatar(m.getUser().getAvatar()),
                        MatchService.initialOf(m.getUser().getUsername()),
                        m.getUser().getId() == creatorId,
                        m.getUser().getId() == userId))
                .toList();

        List<GroupMessageView> messageViews = messages.findByGroupChatIdOrderByCreatedAtAscIdAsc(groupId).stream()
                .map(message -> toView(message, userId))
                .toList();

        // only the creator can add people, and only from their own matches who aren't in yet
        boolean isCreator = creatorId == userId;
        List<MatchOption> addOptions = List.of();
        if (isCreator && all.size() < GroupChat.MAX_MEMBERS) {
            Set<Long> inGroup = new HashSet<>();
            all.forEach(m -> inGroup.add(m.getUser().getId()));
            addOptions = toOptions(activeMatchUsers(userId).values().stream()
                    .filter(u -> !inGroup.contains(u.getId()))
                    .toList());
        }

        return new GroupChatView(groupId, group.getName(), isCreator, memberViews, messageViews, addOptions);
    }

    // Messages newer than afterId, used by the chat page to check for new messages
    @Transactional
    public List<GroupMessageView> newMessages(long groupId, long userId, long afterId) {
        GroupMember me = requireMember(groupId, userId);
        List<GroupMessageView> views = messages
                .findByGroupChatIdAndIdGreaterThanOrderByCreatedAtAscIdAsc(groupId, afterId).stream()
                .map(message -> toView(message, userId))
                .toList();
        if (!views.isEmpty()) {
            me.markRead(Instant.now());
        }
        return views;
    }

    // Every member can send. Throws IllegalArgumentException with a message if the text isn't allowed.
    @Transactional
    public void sendMessage(long groupId, long userId, String text) {
        GroupMember me = requireMember(groupId, userId);

        String body = text == null ? "" : text.replace("\r\n", "\n").strip();
        if (body.isEmpty()) {
            throw new IllegalArgumentException(MatchService.EMPTY_MESSAGE);
        }
        if (body.codePointCount(0, body.length()) > ChatMessage.MAX_LENGTH) {
            throw new IllegalArgumentException(MatchService.MESSAGE_TOO_LONG);
        }

        messages.save(new GroupMessage(me.getGroupChat(), me.getUser(), body));
        me.markRead(Instant.now());
    }

    // Only the creator can add people, and only from their own matches.
    // Throws IllegalArgumentException with a message for the player.
    @Transactional
    public void addMembers(long groupId, long userId, List<Long> ids) {
        GroupChat group = groups.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        if (group.getCreator().getId() != userId) {
            throw new IllegalArgumentException(ONLY_CREATOR);
        }
        if (members.findByGroupChatIdAndUserId(groupId, userId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        Set<Long> wanted = distinct(ids);
        if (wanted.isEmpty()) {
            throw new IllegalArgumentException(PICK_SOMEONE);
        }

        List<GroupMember> current = members.findMembers(groupId);
        if (current.size() + wanted.size() > GroupChat.MAX_MEMBERS) {
            throw new IllegalArgumentException(GROUP_FULL);
        }

        Set<Long> inGroup = new HashSet<>();
        current.forEach(m -> inGroup.add(m.getUser().getId()));
        Map<Long, User> mine = activeMatchUsers(userId);
        for (Long id : wanted) {
            if (inGroup.contains(id)) {
                throw new IllegalArgumentException(ALREADY_IN);
            }
            if (!mine.containsKey(id)) {
                throw new IllegalArgumentException(ONLY_MATCHES);
            }
        }

        try {
            for (Long id : wanted) {
                members.saveAndFlush(new GroupMember(group, mine.get(id)));
            }
        } catch (DataIntegrityViolationException e) {
            throw new IllegalArgumentException(ALREADY_IN);
        }
    }

    // Any member can leave. If the creator leaves, the member who has been in the group longest becomes the
    // creator. When the last member leaves the group is deleted. Returns the group's name.
    @Transactional
    public String leave(long groupId, long userId) {
        GroupChat group = groups.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String name = group.getName();
        removeLockedMember(group, userId);
        return name;
    }

    // Total unread messages across all of a player's groups
    @Transactional(readOnly = true)
    public long unreadMessageCount(Long userId) {
        if (userId == null) {
            return 0;
        }
        return unreadByGroup(userId).values().stream().mapToLong(Long::longValue).sum();
    }

    // Removes this player from every group and deletes their messages (used when an admin deletes a user)
    @Transactional
    public void deleteAllForUser(long userId) {
        messages.deleteAllBySender(userId);
        for (GroupMember mine : List.copyOf(members.findForUser(userId))) {
            GroupChat group = groups.findByIdForUpdate(mine.getGroupChat().getId()).orElse(null);
            if (group != null) {
                removeLockedMember(group, userId);
            }
        }
    }

    private void removeLockedMember(GroupChat group, long userId) {
        List<GroupMember> all = members.findMembers(group.getId());
        GroupMember leaving = all.stream().filter(m -> m.getUser().getId() == userId).findFirst().orElse(null);
        if (leaving == null) {
            return;
        }

        // Remove first, then determine the next creator from the remaining rows under the
        // same group-row lock. This prevents a concurrent leave from choosing a departed member.
        members.delete(leaving);
        members.flush();

        List<GroupMember> rest = members.findMembers(group.getId());
        if (rest.isEmpty()) {
            messages.deleteAllForGroup(group.getId());
            groups.deleteById(group.getId());
        } else if (group.getCreator().getId() == userId) {
            group.setCreator(rest.get(0).getUser());
        }
    }

    private void removeMember(GroupChat staleGroup, long userId) {
        GroupChat group = groups.findByIdForUpdate(staleGroup.getId()).orElse(null);
        if (group != null) {
            removeLockedMember(group, userId);
        }
    }

    private GroupMember requireMember(long groupId, long userId) {
        return members.findByGroupChatIdAndUserId(groupId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // the other player in each of this player's active matches, by id
    private Map<Long, User> activeMatchUsers(long userId) {
        Map<Long, User> result = new LinkedHashMap<>();
        for (PlayerMatch match : matches.findActiveForUser(userId)) {
            User other = match.other(userId);
            result.put(other.getId(), other);
        }
        return result;
    }

    private static List<MatchOption> toOptions(java.util.Collection<User> players) {
        return players.stream()
                .sorted(Comparator.comparing(u -> u.getUsername().toLowerCase()))
                .map(u -> new MatchOption(u.getId(), u.getUsername(),
                        MatchService.safeAvatar(u.getAvatar()), MatchService.initialOf(u.getUsername())))
                .toList();
    }

    private static Set<Long> distinct(List<Long> ids) {
        Set<Long> result = new LinkedHashSet<>();
        if (ids != null) {
            for (Long id : ids) {
                if (id != null) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    private Map<Long, Long> unreadByGroup(long userId) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : messages.countUnreadByGroup(userId)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    private static GroupMessageView toView(GroupMessage message, long userId) {
        return new GroupMessageView(
                message.getId(),
                message.getSender().getId() == userId,
                message.getSender().getUsername(),
                message.getBody(),
                MatchService.MESSAGE_TIME.format(message.getCreatedAt()),
                message.getCreatedAt().toString());
    }

    private static String preview(GroupMessage message, long userId) {
        String text = message.getBody().replace('\n', ' ');
        if (text.codePointCount(0, text.length()) > PREVIEW_LENGTH) {
            text = text.substring(0, text.offsetByCodePoints(0, PREVIEW_LENGTH)) + "…";
        }
        String who = message.getSender().getId() == userId ? "You" : message.getSender().getUsername();
        return who + ": " + text;
    }
}
