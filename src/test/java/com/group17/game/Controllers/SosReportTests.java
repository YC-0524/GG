package com.group17.game.Controllers;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.group17.game.Models.SosPost;
import com.group17.game.Models.SosPostRepository;
import com.group17.game.Models.SosReply;
import com.group17.game.Models.SosReplyRepository;
import com.group17.game.Models.SosReport;
import com.group17.game.Models.SosReportRepository;
import com.group17.game.Models.SosStatus;
import com.group17.game.Models.SosType;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// US 55: reporting SOS posts and replies, and moderators removing them
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:sos-report-tests;DB_CLOSE_DELAY=-1",
    "discord.oauth.client_id=test",
    "discord.oauth.client_secret=test",
    "discord.oauth.redirect_uri=http://localhost/auth/discord/callback",
    "discord.oauth.oauth_uri=http://localhost/auth/login"
})
@AutoConfigureMockMvc
@Transactional
class SosReportTests {

    private static final String QUEUE = "/report/review";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired SosPostRepository posts;
    @Autowired SosReplyRepository replies;
    @Autowired SosReportRepository reports;

    // helpers
    private User register(String name, UserRole role) {
        User user = new User(name, name + "@example.com", "a".repeat(64));
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private User register(String name) {
        return register(name, UserRole.USER);
    }

    private RequestPostProcessor loginAs(User user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
    }

    private SosPost createPost(User author, String title) {
        return posts.saveAndFlush(new SosPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, title, "", List.of()));
    }

    private SosReply createReply(SosPost post, User author, String text) {
        return replies.saveAndFlush(new SosReply(post, author, text));
    }

    private ResultActions reportPost(User user, SosPost post, String reason) throws Exception {
        return mockMvc.perform(post("/sos/" + post.getId() + "/report")
                .param("reason", reason)
                .param("description", "Not about the game")
                .with(csrf())
                .with(loginAs(user)));
    }

    private ResultActions reportReply(User user, SosPost post, SosReply reply, String reason) throws Exception {
        return mockMvc.perform(post("/sos/" + post.getId() + "/replies/" + reply.getId() + "/report")
                .param("reason", reason)
                .with(csrf())
                .with(loginAs(user)));
    }

    private ResultActions moderate(User moderator, SosReport report, String action) throws Exception {
        return mockMvc.perform(post("/report/sos/" + report.getId() + "/" + action)
                .with(csrf())
                .with(loginAs(moderator)));
    }

    private SosReport onlyReport() {
        List<SosReport> all = reports.findAll();
        assertEquals(1, all.size());
        return all.get(0);
    }
    

    // reporting
    @Test
    void anyPlayerCanReportAPost() throws Exception {
        User author = register("Author");
        User reporter = register("Reporter");
        SosPost post = createPost(author, "Selling accounts here");

        reportPost(reporter, post, "spam")
                .andExpect(redirectedUrl("/sos/" + post.getId()))
                .andExpect(flash().attribute("success", "Thanks. A moderator will review your report."));

        SosReport report = onlyReport();
        assertEquals(reporter.getId(), report.getReporter().getId());
        assertEquals(post.getId(), report.getPost().getId());
        assertNull(report.getReply());
        assertEquals("spam", report.getReason());
        assertEquals("Not about the game", report.getDescription());
        assertFalse(report.isResolved());
    }

    @Test
    void anyPlayerCanReportAReply() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Ender Dragon help");
        SosReply reply = createReply(post, register("Rude"), "Rude reply");

        reportReply(register("Reporter"), post, reply, "harassment")
                .andExpect(redirectedUrl("/sos/" + post.getId()));

        SosReport report = onlyReport();
        assertEquals(reply.getId(), report.getReply().getId());
        assertEquals(post.getId(), report.getPost().getId());
    }

    @Test
    void cannotReportYourOwnPostOrReply() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "My SOS");
        SosReply own = createReply(post, author, "My own reply");

        reportPost(author, post, "spam")
                .andExpect(flash().attribute("error", "You can't report your own SOS."));
        reportReply(author, post, own, "spam")
                .andExpect(flash().attribute("error", "You can't report your own reply."));

        assertEquals(0, reports.count());
    }

    @Test
    void cannotReportTheSameThingTwice() throws Exception {
        User reporter = register("Reporter");
        SosPost post = createPost(register("Author"), "Some SOS");

        reportPost(reporter, post, "spam");
        reportPost(reporter, post, "offensive")
                .andExpect(flash().attribute("error", "You already reported this SOS."));

        assertEquals(1, reports.count());
    }

    @Test
    void reasonMustBeFromTheList() throws Exception {
        SosPost post = createPost(register("Author"), "Some SOS");

        reportPost(register("Reporter"), post, "fake")
                .andExpect(flash().attribute("error", "Please choose a reason for the report."));

        assertEquals(0, reports.count());
    }

    @Test
    void mustBeLoggedInToReport() throws Exception {
        SosPost post = createPost(register("Author"), "Some SOS");

        mockMvc.perform(post("/sos/" + post.getId() + "/report").param("reason", "spam").with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertEquals(0, reports.count());
    }

    @Test
    void postPageShowsReportFormToOthersOnly() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Some SOS");

        mockMvc.perform(get("/sos/" + post.getId()).with(loginAs(register("Other"))))
                .andExpect(content().string(containsString("/sos/" + post.getId() + "/report")));
        mockMvc.perform(get("/sos/" + post.getId()).with(loginAs(author)))
                .andExpect(content().string(not(containsString("/sos/" + post.getId() + "/report"))));
    }

    // the moderator queue

    @Test
    void reportReachesTheModeratorQueue() throws Exception {
        User moderator = register("Mod", UserRole.MODERATOR);
        SosPost post = createPost(register("Author"), "Selling accounts here");
        SosReply reply = createReply(post, register("Rude"), "Rude reply text");
        reportPost(register("Reporter1"), post, "spam");
        reportReply(register("Reporter2"), post, reply, "harassment");

        mockMvc.perform(get(QUEUE).with(loginAs(moderator)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SOS Reports")))
                .andExpect(content().string(containsString("Selling accounts here")))
                .andExpect(content().string(containsString("Reply: Rude reply text")))
                .andExpect(content().string(containsString("Reason: Spam")))
                .andExpect(content().string(containsString("Reason: Harassment")))
                .andExpect(content().string(containsString("Remove SOS")))
                .andExpect(content().string(containsString("Remove reply")));
    }

    // removing

    @Test
    void removedPostDisappearsForEveryone() throws Exception {
        User moderator = register("Mod", UserRole.MODERATOR);
        User author = register("Author");
        User viewer = register("Viewer");
        SosPost post = createPost(author, "Selling accounts here");
        reportPost(register("Reporter"), post, "spam");

        moderate(moderator, onlyReport(), "remove").andExpect(redirectedUrl(QUEUE));

        assertTrue(posts.findById(post.getId()).orElseThrow().isRemoved());
        assertTrue(onlyReport().isResolved());
        assertEquals(SosReport.REMOVED, onlyReport().getOutcome());

        // gone from the hub, for the author too, and its page sends people back to the hub
        for (User who : List.of(viewer, author, moderator)) {
            mockMvc.perform(get("/sos").with(loginAs(who)))
                    .andExpect(content().string(not(containsString("Selling accounts here"))));
            mockMvc.perform(get("/sos/" + post.getId()).with(loginAs(who)))
                    .andExpect(redirectedUrl("/sos"))
                    .andExpect(flash().attribute("error", "That SOS was removed by a moderator."));
        }

        // no more replies or reports on it
        mockMvc.perform(post("/sos/" + post.getId() + "/replies").param("text", "Hello")
                .with(csrf()).with(loginAs(viewer)))
                .andExpect(redirectedUrl("/sos"));
        assertEquals(0, replies.count());

        // and it's no longer in the queue
        mockMvc.perform(get(QUEUE).with(loginAs(moderator)))
                .andExpect(content().string(containsString("There are no open SOS reports.")));
    }

    @Test
    void removedReplyDisappearsAndItsPostReopens() throws Exception {
        User moderator = register("Mod", UserRole.MODERATOR);
        User author = register("Author");
        User helper = register("Helper");
        SosPost post = createPost(author, "Ender Dragon help");
        SosReply reply = createReply(post, helper, "Bad answer text");
        // it had been marked helpful before it was reported
        mockMvc.perform(post("/sos/" + post.getId() + "/replies/" + reply.getId() + "/helpful")
                .with(csrf()).with(loginAs(author)));
        assertEquals(SosStatus.SOLVED, posts.findById(post.getId()).orElseThrow().getStatus());

        reportReply(register("Reporter"), post, reply, "offensive");
        moderate(moderator, onlyReport(), "remove").andExpect(redirectedUrl(QUEUE));

        SosReply removed = replies.findById(reply.getId()).orElseThrow();
        assertTrue(removed.isRemoved());
        assertFalse(removed.isHelpful());
        assertEquals(SosStatus.OPEN, posts.findById(post.getId()).orElseThrow().getStatus());
        assertFalse(posts.findById(post.getId()).orElseThrow().isRemoved()); // only the reply goes

        mockMvc.perform(get("/sos/" + post.getId()).with(loginAs(author)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Bad answer text"))))
                .andExpect(content().string(containsString("0 replies")));
        assertEquals(0, replies.countByAuthorIdAndHelpfulTrueAndRemovedFalse(helper.getId()));
    }

    @Test
    void oneRemovalClosesEveryReportAboutTheSamePost() throws Exception {
        User moderator = register("Mod", UserRole.MODERATOR);
        SosPost post = createPost(register("Author"), "Some SOS");
        reportPost(register("Reporter1"), post, "spam");
        reportPost(register("Reporter2"), post, "offensive");
        SosReport first = reports.findAll().get(0);

        moderate(moderator, first, "remove");

        assertTrue(reports.findAll().stream().allMatch(SosReport::isResolved));
    }

    @Test
    void dismissKeepsThePost() throws Exception {
        User moderator = register("Mod", UserRole.MODERATOR);
        SosPost post = createPost(register("Author"), "Fine SOS");
        reportPost(register("Reporter"), post, "spam");

        moderate(moderator, onlyReport(), "dismiss").andExpect(redirectedUrl(QUEUE));

        assertFalse(posts.findById(post.getId()).orElseThrow().isRemoved());
        assertTrue(onlyReport().isResolved());
        assertEquals(SosReport.DISMISSED, onlyReport().getOutcome());
    }

    @Test
    void onlyModeratorsAndAdminsCanRemoveOrDismiss() throws Exception {
        SosPost post = createPost(register("Author"), "Some SOS");
        reportPost(register("Reporter"), post, "spam");
        SosReport report = onlyReport();

        moderate(register("Regular"), report, "remove").andExpect(status().isForbidden());
        moderate(register("Regular2"), report, "dismiss").andExpect(status().isForbidden());
        assertFalse(posts.findById(post.getId()).orElseThrow().isRemoved());
        assertFalse(onlyReport().isResolved());

        moderate(register("Admin", UserRole.ADMIN), report, "remove").andExpect(redirectedUrl(QUEUE));
        assertTrue(posts.findById(post.getId()).orElseThrow().isRemoved());
    }

    // admin delete

    @Test
    void adminCanDeleteUsersInvolvedInSosReports() throws Exception {
        User admin = register("Admin", UserRole.ADMIN);
        User author = register("Author");
        User reporter = register("Reporter");
        SosPost post = createPost(author, "Some SOS");
        SosReply reply = createReply(post, register("Helper"), "Some reply");
        reportPost(reporter, post, "spam");
        reportReply(reporter, post, reply, "spam");

        // the reporter
        mockMvc.perform(post("/dashboard/admin/users/" + reporter.getId() + "/delete")
                .with(csrf()).with(loginAs(admin)))
                .andExpect(redirectedUrl("/dashboard/admin"));
        users.flush();
        assertFalse(users.existsById(reporter.getId()));
        assertEquals(0, reports.count());

        // the author of a reported post
        reportPost(register("Reporter2"), post, "spam");
        mockMvc.perform(post("/dashboard/admin/users/" + author.getId() + "/delete")
                .with(csrf()).with(loginAs(admin)))
                .andExpect(redirectedUrl("/dashboard/admin"));
        users.flush();
        assertFalse(users.existsById(author.getId()));
        assertEquals(0, reports.count());
        assertEquals(0, posts.count());
    }
}