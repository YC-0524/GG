package com.group17.game.Controllers;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.group17.game.Models.SosPost;
import com.group17.game.Models.SosPostRepository;
import com.group17.game.Models.SosReply;
import com.group17.game.Models.SosReplyRepository;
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

// US 53: replying to an SOS and marking a reply helpful
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:sos-reply-tests;DB_CLOSE_DELAY=-1",
    "discord.oauth.client_id=test",
    "discord.oauth.client_secret=test",
    "discord.oauth.redirect_uri=http://localhost/auth/discord/callback",
    "discord.oauth.oauth_uri=http://localhost/auth/login"
})
@AutoConfigureMockMvc
@Transactional
class SosReplyTests {

    private static final String BASE = "/sos";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired SosPostRepository posts;
    @Autowired SosReplyRepository replies;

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

    private ResultActions reply(User user, SosPost post, String text) throws Exception {
        return mockMvc.perform(post(BASE + "/" + post.getId() + "/replies")
                .param("text", text)
                .with(csrf())
                .with(loginAs(user)));
    }

    private ResultActions markHelpful(User user, SosPost post, SosReply reply) throws Exception {
        return mockMvc.perform(post(BASE + "/" + post.getId() + "/replies/" + reply.getId() + "/helpful")
                .with(csrf())
                .with(loginAs(user)));
    }

    private SosPost reload(SosPost post) {
        return posts.findById(post.getId()).orElseThrow();
    }

    private SosReply reload(SosReply reply) {
        return replies.findById(reply.getId()).orElseThrow();
    }

    // replying

    @Test
    void anyPlayerCanReply() throws Exception {
        User author = register("Author");
        User helper = register("Helper");
        SosPost post = createPost(author, "Ender Dragon help");

        reply(helper, post, "  Destroy the crystals first.  ")
                .andExpect(redirectedUrl(BASE + "/" + post.getId()))
                .andExpect(flash().attribute("success", "Your reply has been posted."));

        List<SosReply> saved = replies.findByPostIdOrderByHelpfulDescCreatedAtAscIdAsc(post.getId());
        assertEquals(1, saved.size());
        assertEquals("Destroy the crystals first.", saved.get(0).getText());
        assertEquals(helper.getId(), saved.get(0).getAuthor().getId());
        assertFalse(saved.get(0).isHelpful());

        mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(author)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Destroy the crystals first.")))
                .andExpect(content().string(containsString("1 reply")));
    }

    @Test
    void authorCanReplyToTheirOwnPost() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Ender Dragon help");

        reply(author, post, "Update: I'm on hard mode.")
                .andExpect(redirectedUrl(BASE + "/" + post.getId()));

        assertEquals(1, replies.count());
    }

    @Test
    void blankReplyIsRejected() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Ender Dragon help");

        reply(register("Helper"), post, "   ")
                .andExpect(redirectedUrl(BASE + "/" + post.getId()))
                .andExpect(flash().attribute("error", "Please write a reply."));

        assertEquals(0, replies.count());
    }

    @Test
    void replyOver500CharactersIsRejectedAndKept() throws Exception {
        User author = register("Author");
        User helper = register("Helper");
        SosPost post = createPost(author, "Ender Dragon help");
        String tooLong = "a".repeat(501);

        MvcResult result = reply(helper, post, tooLong)
                .andExpect(flash().attribute("error", "Replies can be at most 500 characters."))
                .andReturn();
        assertEquals(0, replies.count());

        // the form gets the text back so it isn't lost
        mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(helper)).flashAttrs(result.getFlashMap()))
                .andExpect(content().string(containsString(tooLong)));
    }

    @Test
    void replyToUnknownPostGoesBackToHub() throws Exception {
        mockMvc.perform(post(BASE + "/999999/replies")
                .param("text", "Hello")
                .with(csrf())
                .with(loginAs(register("Helper"))))
                .andExpect(redirectedUrl(BASE))
                .andExpect(flash().attribute("error", "That SOS could not be found."));
    }

    @Test
    void mustBeLoggedInToReply() throws Exception {
        SosPost post = createPost(register("Author"), "Ender Dragon help");

        mockMvc.perform(post(BASE + "/" + post.getId() + "/replies").param("text", "Hello").with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertEquals(0, replies.count());
    }

    // marking a reply helpful

    @Test
    void authorCanMarkReplyHelpfulWhichSolvesThePost() throws Exception {
        User author = register("Author");
        User helper = register("Helper");
        SosPost post = createPost(author, "Ender Dragon help");
        SosReply answer = createReply(post, helper, "Destroy the crystals first.");

        markHelpful(author, post, answer)
                .andExpect(redirectedUrl(BASE + "/" + post.getId()))
                .andExpect(flash().attribute("success", "Marked as helpful. Your SOS is now solved."));

        assertTrue(reload(answer).isHelpful());
        assertEquals(SosStatus.SOLVED, reload(post).getStatus());

        mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(author)))
                .andExpect(content().string(containsString("class=\"sos-helpful-badge\"")))
                .andExpect(content().string(containsString(">Solved<")))
                .andExpect(content().string(not(containsString("Mark as helpful</button>"))));
    }

    @Test
    void onlyTheAuthorSeesAndCanUseMarkHelpful() throws Exception {
        User author = register("Author");
        User helper = register("Helper");
        User other = register("Other");
        SosPost post = createPost(author, "Ender Dragon help");
        SosReply answer = createReply(post, helper, "Destroy the crystals first.");

        mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(author)))
                .andExpect(content().string(containsString("Mark as helpful</button>")));
        mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(other)))
                .andExpect(content().string(not(containsString("Mark as helpful</button>"))));

        markHelpful(other, post, answer).andExpect(status().isForbidden());
        markHelpful(helper, post, answer).andExpect(status().isForbidden());

        assertFalse(reload(answer).isHelpful());
        assertEquals(SosStatus.OPEN, reload(post).getStatus());
    }

    @Test
    void onlyOneReplyCanBeMarkedHelpful() throws Exception {
        User author = register("Author");
        User helper = register("Helper");
        SosPost post = createPost(author, "Ender Dragon help");
        SosReply first = createReply(post, helper, "First answer");
        SosReply second = createReply(post, register("Helper2"), "Second answer");

        markHelpful(author, post, first);
        markHelpful(author, post, second)
                .andExpect(flash().attribute("error", "This SOS is already solved."));

        assertTrue(reload(first).isHelpful());
        assertFalse(reload(second).isHelpful());
    }

    @Test
    void authorCannotMarkTheirOwnReplyHelpful() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Ender Dragon help");
        SosReply own = createReply(post, author, "Never mind, I figured it out.");

        markHelpful(author, post, own)
                .andExpect(flash().attribute("error", "You can't mark your own reply as helpful."));

        assertFalse(reload(own).isHelpful());
        assertEquals(SosStatus.OPEN, reload(post).getStatus());
    }

    @Test
    void replyFromAnotherPostCannotBeMarked() throws Exception {
        User author = register("Author");
        User helper = register("Helper");
        SosPost mine = createPost(author, "My SOS");
        SosPost theirs = createPost(register("Someone"), "Their SOS");
        SosReply elsewhere = createReply(theirs, helper, "Answer on another post");

        markHelpful(author, mine, elsewhere)
                .andExpect(flash().attribute("error", "That reply could not be found."));

        assertFalse(reload(elsewhere).isHelpful());
        assertEquals(SosStatus.OPEN, reload(mine).getStatus());
    }

    @Test
    void helpfulReplyIsShownFirst() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Ender Dragon help");
        createReply(post, register("Early"), "Early reply");
        SosReply late = createReply(post, register("Late"), "Late but helpful reply");

        markHelpful(author, post, late);

        String html = mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(author)))
                .andReturn().getResponse().getContentAsString();
        assertTrue(html.indexOf("Late but helpful reply") < html.indexOf("Early reply"));
    }

    @Test
    void playersCanStillReplyAfterSolved() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Ender Dragon help");
        markHelpful(author, post, createReply(post, register("Helper"), "Answer"));

        reply(register("Latecomer"), post, "Another tip")
                .andExpect(flash().attribute("success", "Your reply has been posted."));

        assertEquals(2, replies.count());
    }

    @Test
    void hubShowsSolvedPosts() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Ender Dragon help");
        markHelpful(author, post, createReply(post, register("Helper"), "Answer"));

        mockMvc.perform(get(BASE).with(loginAs(author)))
                .andExpect(content().string(containsString("is-solved")))
                .andExpect(content().string(containsString(">Solved<")));
    }

    // profile

    @Test
    void profileCountsHelpfulAnswers() throws Exception {
        User helper = register("Helper");
        User asker = register("Asker");
        SosPost first = createPost(asker, "First SOS");
        SosPost second = createPost(asker, "Second SOS");
        SosPost third = createPost(asker, "Third SOS");
        markHelpful(asker, first, createReply(first, helper, "Helpful 1"));
        markHelpful(asker, second, createReply(second, helper, "Helpful 2"));
        createReply(third, helper, "Not marked");

        mockMvc.perform(get("/profile/" + helper.getId()).with(loginAs(asker)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Helpful SOS answers: 2")));
    }

    @Test
    void profileWithNoHelpfulAnswersShowsZero() throws Exception {
        User asker = register("Asker");

        mockMvc.perform(get("/profile/" + asker.getId()).with(loginAs(asker)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Helpful SOS answers: 0")));
    }

    // admin delete

    @Test
    void adminCanDeleteUsersWithRepliesAndTheirHelpfulPostsReopen() throws Exception {
        User admin = register("Admin", UserRole.ADMIN);
        User asker = register("Asker");
        User helper = register("Helper");
        SosPost askersPost = createPost(asker, "Asker SOS");
        SosReply answer = createReply(askersPost, helper, "Helpful answer");
        markHelpful(asker, askersPost, answer);

        // deleting the helper removes their reply, so the asker's post is no longer solved
        mockMvc.perform(post("/dashboard/admin/users/" + helper.getId() + "/delete")
                .with(csrf()).with(loginAs(admin)))
                .andExpect(redirectedUrl("/dashboard/admin"));
        users.flush();

        assertFalse(users.existsById(helper.getId()));
        assertFalse(replies.existsById(answer.getId()));
        assertEquals(SosStatus.OPEN, reload(askersPost).getStatus());

        // deleting the asker also removes other players' replies on their post
        createReply(askersPost, register("Other"), "Another reply");
        mockMvc.perform(post("/dashboard/admin/users/" + asker.getId() + "/delete")
                .with(csrf()).with(loginAs(admin)))
                .andExpect(redirectedUrl("/dashboard/admin"));
        users.flush();

        assertFalse(users.existsById(asker.getId()));
        assertEquals(0, posts.count());
        assertEquals(0, replies.count());
    }
}