package com.group17.game.Controllers;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.time.Instant;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;

import com.group17.game.DTOs.GroupViews.GroupChatView;
import com.group17.game.DTOs.GroupViews.GroupMessageView;
import com.group17.game.Models.ChatMessage;
import com.group17.game.Models.CurrentUser;
import com.group17.game.Models.GroupChat;
import com.group17.game.Models.User;
import com.group17.game.Utilities.GroupChatService;

// Group chats (US 49)
@Controller
@RequestMapping("/groups")
public class GroupChatController {
    private final GroupChatService groupChatService;

    public GroupChatController(GroupChatService groupChatService) {
        this.groupChatService = groupChatService;
    }

    // the player's groups, plus the form for starting a new one
    @GetMapping("")
    public String groups(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("groups", groupChatService.myGroups(user.getId()));
        model.addAttribute("matchOptions", groupChatService.matchOptions(user.getId()));
        model.addAttribute("maxNameLength", GroupChat.MAX_NAME_LENGTH);
        return "groups";
    }

    @PostMapping("")
    public String create(@RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "members", required = false) List<Long> members,
            @CurrentUser User user) {
        long groupId;
        try {
            groupId = groupChatService.create(user.getId(), name, members);
        } catch (IllegalArgumentException e) {
            return groupsError(e.getMessage());
        }
        return "redirect:/groups/" + groupId;
    }

    @GetMapping("/{groupId}")
    public String chat(@PathVariable long groupId, Model model, @CurrentUser User user) {
        GroupChatView group;
        try {
            group = groupChatService.openGroup(groupId, user.getId());
        } catch (ResponseStatusException e) {
            return groupsError(GroupChatService.GROUP_UNAVAILABLE);
        }
        model.addAttribute("user", user);
        model.addAttribute("group", group);
        model.addAttribute("maxLength", ChatMessage.MAX_LENGTH);
        return "groupChat";
    }

    @PostMapping("/{groupId}/messages")
    public String send(@PathVariable long groupId, @RequestParam(name = "message", required = false) String message,
            @CurrentUser User user) {
        try {
            groupChatService.sendMessage(groupId, user.getId(), message);
        } catch (ResponseStatusException e) {
            return groupsError(GroupChatService.GROUP_UNAVAILABLE);
        } catch (IllegalArgumentException e) {
            return groupError(groupId, e.getMessage());
        }
        return "redirect:/groups/" + groupId;
    }

    
        // The chat page asks for new messages every few seconds. 404 if the player isn't in the group.
    // afterCreatedAt (timestamp window) is what the page sends; after (message id) still works too.
    @GetMapping("/{groupId}/messages")
    @ResponseBody
    public List<GroupMessageView> newMessages(@PathVariable long groupId,
            @RequestParam(name = "after", defaultValue = "0") long after,
            @RequestParam(name = "afterCreatedAt", required = false) Instant afterCreatedAt,
            @CurrentUser User user) {
        if (afterCreatedAt != null) {
            return groupChatService.newMessages(groupId, user.getId(), afterCreatedAt);
        }
        return groupChatService.newMessages(groupId, user.getId(), after);
    }

    // only the creator, and only from their own matches
    @PostMapping("/{groupId}/members")
    public String addMembers(@PathVariable long groupId,
            @RequestParam(name = "members", required = false) List<Long> members, @CurrentUser User user) {
        try {
            groupChatService.addMembers(groupId, user.getId(), members);
        } catch (ResponseStatusException e) {
            return groupsError(GroupChatService.GROUP_UNAVAILABLE);
        } catch (IllegalArgumentException e) {
            return groupError(groupId, e.getMessage());
        }
        return "redirect:/groups/" + groupId;
    }

    @PostMapping("/{groupId}/leave")
    public String leave(@PathVariable long groupId, @CurrentUser User user) {
        String name;
        try {
            name = groupChatService.leave(groupId, user.getId());
        } catch (ResponseStatusException e) {
            return groupsError(GroupChatService.GROUP_UNAVAILABLE);
        }
        return "redirect:/groups?left=" + UriUtils.encodeQueryParam(name, StandardCharsets.UTF_8);
    }

    private String groupsError(String message) {
        return "redirect:/groups?error=" + UriUtils.encodeQueryParam(message, StandardCharsets.UTF_8);
    }

    private String groupError(long groupId, String message) {
        return "redirect:/groups/" + groupId + "?error=" + UriUtils.encodeQueryParam(message, StandardCharsets.UTF_8);
    }
}