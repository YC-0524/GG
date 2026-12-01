package com.group17.game.Controllers;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.group17.game.Models.AgeRange;
import com.group17.game.Models.GroupChatRepository;
import com.group17.game.Models.GroupMemberRepository;
import com.group17.game.Models.GroupMessageRepository;
import com.group17.game.Models.PlayerMatch;
import com.group17.game.Models.PlayerMatchRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;
import com.group17.game.Utilities.GroupChatService;

// US 49: group chat with several matches
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupChatTests {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired PlayerMatchRepository matches;
    @Autowired GroupChatRepository groups;
    @Autowired GroupMemberRepository groupMembers;
    @Autowired GroupMessageRepository groupMessages;
    @Autowired GroupChatService groupChatService;

    // helper functions
    private User register(String name) {
        User user = new User(name, name + "@example.com", "a".repeat(64));
        user.setAgeRange(AgeRange.AGE_18_24);
        return users.saveAndFlush(user);
    }

    private RequestPostProcessor loginAs(User user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
    }

    private ResultActions like(User sender, User target) throws Exception {
        return mockMvc.perform(post("/dashboard/players/" + target.getId() + "/like")
                .with(csrf()).with(loginAs(sender)));
    }

    // both players like each other, so they become matches
    private void matchUp(User first, User second) throws Exception {
        like(first, second);
        like(second, first);
    }

    private void unmatch(User actor, User other) throws Exception {
        PlayerMatch match = matches.findByUserAIdAndUserBId(Math.min(actor.getId(), other.getId()),
                Math.max(actor.getId(), other.getId())).orElseThrow();
        mockMvc.perform(post("/matches/" + match.getId() + "/unmatch").with(csrf()).with(loginAs(actor)));
    }

    // returns where the player was sent
    private String create(User creator, String name, User... invited) throws Exception {
        MockHttpServletRequestBuilder request = post("/groups").param("name", name)
                .with(csrf()).with(loginAs(creator));
        for (User user : invited) {
            request.param("members", String.valueOf(user.getId()));
        }
        return mockMvc.perform(request).andReturn().getResponse().getRedirectedUrl();
    }

    private long createGroup(User creator, String name, User... invited) throws Exception {
        String url = create(creator, name, invited);
        assertTrue(url.startsWith("/groups/"), url);
        return Long.parseLong(url.substring("/groups/".length()));
    }

    private String send(User sender, long groupId, String text) throws Exception {
        return mockMvc.perform(post("/groups/" + groupId + "/messages")
                .param("message", text).with(csrf()).with(loginAs(sender)))
                .andReturn().getResponse().getRedirectedUrl();
    }

    private String add(User actor, long groupId, User... people) throws Exception {
        MockHttpServletRequestBuilder request = post("/groups/" + groupId + "/members")
                .with(csrf()).with(loginAs(actor));
        for (User user : people) {
            request.param("members", String.valueOf(user.getId()));
        }
        return mockMvc.perform(request).andReturn().getResponse().getRedirectedUrl();
    }

    private String leave(User actor, long groupId) throws Exception {
        return mockMvc.perform(post("/groups/" + groupId + "/leave").with(csrf()).with(loginAs(actor)))
                .andReturn().getResponse().getRedirectedUrl();
    }

    private int memberCount(long groupId) {
        return groupMembers.findMembers(groupId).size();
    }

    private long creatorId(long groupId) {
        return groups.findWithCreator(groupId).orElseThrow().getCreator().getId();
    }

    // starting a group

    @Test
    void canStartAGroupWithTwoToFourMatches() throws Exception {
        User alice = register("gAlice1"), bob = register("gBob1"), carol = register("gCarol1");
        User dave = register("gDave1"), erin = register("gErin1");
        for (User other : List.of(bob, carol, dave, erin)) {
            matchUp(alice, other);
        }

        long small = createGroup(alice, "Small squad", bob, carol);
        assertEquals(3, memberCount(small));
        assertEquals(alice.getId(), creatorId(small));

        long big = createGroup(alice, "Big squad", bob, carol, dave, erin);
        assertEquals(5, memberCount(big)); // 5 people at most
    }

    @Test
    void badGroupsAreRejected() throws Exception {
        User alice = register("gAlice2"), bob = register("gBob2"), carol = register("gCarol2");
        User dave = register("gDave2"), erin = register("gErin2"), frank = register("gFrank2");
        User stranger = register("gStranger2"), gone = register("gGone2");
        for (User other : List.of(bob, carol, dave, erin, frank, gone)) {
            matchUp(alice, other);
        }
        unmatch(alice, gone);

        List<String> results = List.of(
                create(alice, "Too few", bob), // only 1 match
                create(alice, "Too many", bob, carol, dave, erin, frank), // 5 matches would make 6 people
                create(alice, "   ", bob, carol), // no name
                create(alice, "x".repeat(51), bob, carol), // name too long
                create(alice, "Not matched", bob, stranger), // not one of their matches
                create(alice, "Unmatched", bob, gone)); // match was ended

        for (String url : results) {
            assertTrue(url.startsWith("/groups?error="), url);
        }
        assertEquals(0, groups.count());
    }

    // messages

    @Test
    void everyMemberCanSendAndMessagesAreOldestToNewest() throws Exception {
        User alice = register("gAlice3"), bob = register("gBob3"), carol = register("gCarol3");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);

        assertEquals("/groups/" + groupId, send(alice, groupId, "first"));
        send(bob, groupId, "second");
        send(carol, groupId, "third");

        mockMvc.perform(get("/groups/" + groupId + "/messages").with(loginAs(carol)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].body").value("first"))
                .andExpect(jsonPath("$[0].senderName").value("gAlice3"))
                .andExpect(jsonPath("$[0].mine").value(false))
                .andExpect(jsonPath("$[1].body").value("second"))
                .andExpect(jsonPath("$[2].body").value("third"))
                .andExpect(jsonPath("$[2].mine").value(true));
    }

    @Test
    void nonMembersCannotUseTheGroup() throws Exception {
        User alice = register("gAlice4"), bob = register("gBob4"), carol = register("gCarol4");
        User eve = register("gEve4");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);

        mockMvc.perform(get("/groups/" + groupId).with(loginAs(eve)))
                .andExpect(status().is3xxRedirection());
        assertTrue(send(eve, groupId, "hi").startsWith("/groups?error="));
        mockMvc.perform(get("/groups/" + groupId + "/messages").with(loginAs(eve)))
                .andExpect(status().isNotFound());
        assertEquals(0, groupMessages.count());
    }

    @Test
    void nonMembersCannotLeaveOrAddOrSeeTheName() throws Exception {
        User alice = register("gAlice19"), bob = register("gBob19"), carol = register("gCarol19");
        User eve = register("gEve19"), dave = register("gDave19");
        matchUp(alice, bob);
        matchUp(alice, carol);
        matchUp(eve, dave);
        long groupId = createGroup(alice, "Secret squad", bob, carol);

        String left = leave(eve, groupId);
        assertTrue(left.startsWith("/groups?error="), left);
        assertFalse(left.contains("Secret"), left);

        // same answer as a group that doesn't exist, not "only the creator can add people"
        String added = add(eve, groupId, dave);
        assertTrue(added.startsWith("/groups?error="), added);
        assertEquals(added, add(eve, groupId + 1000, dave));

        assertEquals(3, memberCount(groupId));
    }

    @Test
    void unmatchingRemovesTheInvitedPlayerFromTheCreatorsGroups() throws Exception {
        User alice = register("gAlice16"), bob = register("gBob16"), carol = register("gCarol16");
        User dave = register("gDave16");
        matchUp(alice, bob);
        matchUp(alice, carol);
        matchUp(alice, dave);
        long groupId = createGroup(alice, "Squad", bob, carol, dave);

        unmatch(bob, alice); // the invited player unmatches
        unmatch(alice, carol); // the creator unmatches

        assertEquals(2, memberCount(groupId));
        assertTrue(groupMembers.findByGroupChatIdAndUserId(groupId, bob.getId()).isEmpty());
        assertTrue(groupMembers.findByGroupChatIdAndUserId(groupId, carol.getId()).isEmpty());
        assertTrue(send(bob, groupId, "still here?").startsWith("/groups?error="));
        assertEquals("/groups/" + groupId, send(dave, groupId, "hi"));
    }

    @Test
    void unmatchingKeepsGroupsSomeoneElseStarted() throws Exception {
        User alice = register("gAlice17"), bob = register("gBob17"), carol = register("gCarol17");
        matchUp(carol, alice);
        matchUp(carol, bob);
        matchUp(alice, bob);
        long groupId = createGroup(carol, "Carol's squad", alice, bob);

        unmatch(alice, bob); // neither of them started the group

        assertEquals(3, memberCount(groupId));
    }

    @Test
    void blockingRemovesTheBlockedPlayerFromTheGroup() throws Exception {
        User alice = register("gAlice18"), bob = register("gBob18"), carol = register("gCarol18");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);

        mockMvc.perform(post("/profile/" + bob.getId() + "/block").with(csrf()).with(loginAs(alice)))
                .andExpect(status().is3xxRedirection());

        assertEquals(2, memberCount(groupId));
        assertTrue(groupMembers.findByGroupChatIdAndUserId(groupId, bob.getId()).isEmpty());
        PlayerMatch ended = matches.findByUserAIdAndUserBId(Math.min(alice.getId(), bob.getId()),
                Math.max(alice.getId(), bob.getId())).orElseThrow();
        assertEquals(alice.getId(), ended.getEndedById()); // the blocker ended it
    }

    @Test
    void messagesCanBeUpTo500Characters() throws Exception {
        User alice = register("gAlice5"), bob = register("gBob5"), carol = register("gCarol5");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);

        assertEquals("/groups/" + groupId, send(alice, groupId, "a".repeat(500)));
        assertTrue(send(alice, groupId, "a".repeat(501)).contains("error="));
        assertTrue(send(alice, groupId, "   ").contains("error="));

        assertEquals(1, groupMessages.count());
    }

    @Test
    void chatPageCanFetchNewMessages() throws Exception {
        User alice = register("gAlice6"), bob = register("gBob6"), carol = register("gCarol6");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);
        send(alice, groupId, "one");
        long firstId = groupMessages.findByGroupChatIdOrderByCreatedAtAscIdAsc(groupId).get(0).getId();
        send(bob, groupId, "two");

        mockMvc.perform(get("/groups/" + groupId + "/messages").param("after", String.valueOf(firstId))
                .with(loginAs(carol)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].body").value("two"));
    }

    @Test
    void newMessagesShowAnUnreadBadgeUntilTheChatIsOpened() throws Exception {
        User alice = register("gAlice7"), bob = register("gBob7"), carol = register("gCarol7");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);
        send(bob, groupId, "hey");
        send(bob, groupId, "want to play?");

        assertEquals(2, groupChatService.unreadMessageCount(alice.getId()));
        assertEquals(0, groupChatService.unreadMessageCount(bob.getId())); // your own messages aren't unread

        mockMvc.perform(get("/groups/" + groupId).with(loginAs(alice)));

        assertEquals(0, groupChatService.unreadMessageCount(alice.getId()));
    }

    // leaving

    @Test
    void anyMemberCanLeave() throws Exception {
        User alice = register("gAlice8"), bob = register("gBob8"), carol = register("gCarol8");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);

        assertEquals("/groups?left=Squad", leave(bob, groupId));

        assertEquals(2, memberCount(groupId));
        assertEquals(alice.getId(), creatorId(groupId));
        // bob is out: he can't open it or send any more
        mockMvc.perform(get("/groups/" + groupId).with(loginAs(bob)))
                .andExpect(status().is3xxRedirection());
        assertTrue(send(bob, groupId, "hello?").startsWith("/groups?error="));
        mockMvc.perform(get("/groups/" + groupId + "/messages").with(loginAs(bob)))
                .andExpect(status().isNotFound());
    }

    @Test
    void creatorLeavingPassesTheRoleToTheLongestStandingMember() throws Exception {
        User alice = register("gAlice9"), bob = register("gBob9"), carol = register("gCarol9");
        User dave = register("gDave9");
        matchUp(alice, bob);
        matchUp(alice, carol);
        matchUp(bob, dave);
        long groupId = createGroup(alice, "Squad", bob, carol);

        leave(alice, groupId);

        assertEquals(2, memberCount(groupId));
        assertEquals(bob.getId(), creatorId(groupId));

        // the new creator can add people from their own matches
        add(bob, groupId, dave);
        assertEquals(3, memberCount(groupId));
    }

    @Test
    void groupIsDeletedWhenTheLastMemberLeaves() throws Exception {
        User alice = register("gAlice10"), bob = register("gBob10"), carol = register("gCarol10");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);
        send(alice, groupId, "hello");

        leave(alice, groupId);
        leave(bob, groupId);
        leave(carol, groupId);

        assertEquals(0, groups.count());
        assertEquals(0, groupMembers.count());
        assertEquals(0, groupMessages.count());
    }

    // adding people

    @Test
    void onlyTheCreatorCanAddPeople() throws Exception {
        User alice = register("gAlice11"), bob = register("gBob11"), carol = register("gCarol11");
        User dave = register("gDave11");
        matchUp(alice, bob);
        matchUp(alice, carol);
        matchUp(bob, dave); // bob has dave as a match too, but isn't the creator
        long groupId = createGroup(alice, "Squad", bob, carol);

        assertTrue(add(bob, groupId, dave).contains("error="));

        assertEquals(3, memberCount(groupId));
    }

    @Test
    void creatorCanOnlyAddTheirOwnMatches() throws Exception {
        User alice = register("gAlice12"), bob = register("gBob12"), carol = register("gCarol12");
        User dave = register("gDave12"), stranger = register("gStranger12");
        matchUp(alice, bob);
        matchUp(alice, carol);
        matchUp(alice, dave);
        long groupId = createGroup(alice, "Squad", bob, carol);

        // someone who isn't one of alice's matches (even if matched with another member)
        matchUp(bob, stranger);
        assertTrue(add(alice, groupId, stranger).contains("error="));
        assertEquals(3, memberCount(groupId));

        assertEquals("/groups/" + groupId, add(alice, groupId, dave));
        assertEquals(4, memberCount(groupId));
    }

    @Test
    void aGroupHasAtMostFivePeopleAndNobodyIsAddedTwice() throws Exception {
        User alice = register("gAlice13"), bob = register("gBob13"), carol = register("gCarol13");
        User dave = register("gDave13"), erin = register("gErin13"), frank = register("gFrank13");
        for (User other : List.of(bob, carol, dave, erin, frank)) {
            matchUp(alice, other);
        }
        long groupId = createGroup(alice, "Squad", bob, carol);

        // already in the group
        assertTrue(add(alice, groupId, bob).contains("error="));
        // 3 + 3 would be 6
        assertTrue(add(alice, groupId, dave, erin, frank).contains("error="));
        assertEquals(3, memberCount(groupId));

        // 3 + 2 is exactly 5
        assertEquals("/groups/" + groupId, add(alice, groupId, dave, erin));
        assertEquals(5, memberCount(groupId));
        assertTrue(add(alice, groupId, frank).contains("error="));
        assertEquals(5, memberCount(groupId));
    }

    // pages

    @Test
    void pagesShowTheGroup() throws Exception {
        User alice = register("gAlice14"), bob = register("gBob14"), carol = register("gCarol14");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Friday squad", bob, carol);
        send(bob, groupId, "see you at 8");

        mockMvc.perform(get("/groups").with(loginAs(carol)))
                .andExpect(status().isOk())
                .andExpect(view().name("groups"))
                .andExpect(model().attribute("groups", hasSize(1)))
                .andExpect(content().string(containsString("Friday squad")));

        mockMvc.perform(get("/groups/" + groupId).with(loginAs(alice)))
                .andExpect(status().isOk())
                .andExpect(view().name("groupChat"))
                .andExpect(content().string(containsString("see you at 8")))
                .andExpect(content().string(containsString("gBob14")));
    }

    // admin deleting a user

    @Test
    void adminCanDeleteAPlayerWhoIsInGroups() throws Exception {
        User admin = register("gAdmin15");
        admin.setRole(UserRole.ADMIN);
        users.saveAndFlush(admin);
        User alice = register("gAlice15"), bob = register("gBob15"), carol = register("gCarol15");
        matchUp(alice, bob);
        matchUp(alice, carol);
        long groupId = createGroup(alice, "Squad", bob, carol);
        send(alice, groupId, "hello");
        send(bob, groupId, "hi");

        mockMvc.perform(post("/dashboard/admin/users/" + alice.getId() + "/delete").with(csrf()).with(loginAs(admin)))
                .andExpect(status().is3xxRedirection());
        users.flush();

        assertFalse(users.existsById(alice.getId()));
        assertEquals(2, memberCount(groupId));
        assertEquals(bob.getId(), creatorId(groupId));
        assertEquals(1, groupMessages.count()); // only bob's message is left
    }
}