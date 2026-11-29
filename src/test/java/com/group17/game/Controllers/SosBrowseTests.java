package com.group17.game.Controllers;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.group17.game.Models.GameEntry;
import com.group17.game.Models.GameEntryRepository;
import com.group17.game.Models.SosPost;
import com.group17.game.Models.SosPostRepository;
import com.group17.game.Models.SosType;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// US 52: browsing and filtering SOS posts
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:sos-browse-tests;DB_CLOSE_DELAY=-1",
    "discord.oauth.client_id=test",
    "discord.oauth.client_secret=test",
    "discord.oauth.redirect_uri=http://localhost/auth/discord/callback",
    "discord.oauth.oauth_uri=http://localhost/auth/login"
})
@AutoConfigureMockMvc
@Transactional
class SosBrowseTests {

    private static final String BASE = "/sos";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired SosPostRepository posts;
    @Autowired GameEntryRepository games;

    private User register(String name) {
        User user = new User(name, name + "@example.com", "a".repeat(64));
        user.setRole(UserRole.USER);
        return users.saveAndFlush(user);
    }

    private RequestPostProcessor loginAs(User user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
    }

    // posts are saved in order, so later posts are newer
    private SosPost createPost(User author, String game, SosType type, String title, String... hashtags) {
        return posts.saveAndFlush(new SosPost(author, game, type, title, "", List.of(hashtags)));
    }

    private String hub(User viewer, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(loginAs(viewer)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // checks that each title appears, in this order
    private void assertOrder(String html, String... titles) {
        int last = -1;
        for (String title : titles) {
            int at = html.indexOf(title);
            assertTrue(at > last, title + " should come after the previous post");
            last = at;
        }
    }

    @Test
    void gamesOnMyListComeFirstThenNewest() throws Exception {
        User author = register("Author");
        User viewer = register("Viewer");
        games.saveAndFlush(new GameEntry(viewer, "Valorant", "Gold 2"));

        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Old Minecraft SOS");
        createPost(author, "Valorant", SosType.NEED_TEAMMATE_NOW, "Old Valorant SOS");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "New Minecraft SOS");
        createPost(author, "Valorant", SosType.NEED_TEAMMATE_NOW, "New Valorant SOS");

        String html = hub(viewer, get(BASE));

        assertOrder(html, "New Valorant SOS", "Old Valorant SOS", "New Minecraft SOS", "Old Minecraft SOS");
        assertTrue(html.contains("On your list"));
    }

    @Test
    void withoutGamesOnListPostsAreNewestFirst() throws Exception {
        User author = register("Author");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "First SOS");
        createPost(author, "Valorant", SosType.SINGLE_PLAYER_TIPS, "Second SOS");

        String html = hub(register("Viewer"), get(BASE));

        assertOrder(html, "Second SOS", "First SOS");
        assertFalse(html.contains("On your list"));
    }

    @Test
    void filterByGame() throws Exception {
        User author = register("Author");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Minecraft SOS");
        createPost(author, "Valorant", SosType.SINGLE_PLAYER_TIPS, "Valorant SOS");

        String html = hub(author, get(BASE).param("game", "valorant"));

        assertTrue(html.contains("Valorant SOS"));
        assertFalse(html.contains("Minecraft SOS"));
        assertTrue(html.contains("Clear filters"));
    }

    @Test
    void filterByType() throws Exception {
        User author = register("Author");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Tips SOS");
        createPost(author, "Minecraft", SosType.NEED_TEAMMATE_NOW, "Teammate SOS");

        String html = hub(author, get(BASE).param("type", "NEED_TEAMMATE_NOW"));

        assertTrue(html.contains("Teammate SOS"));
        assertFalse(html.contains("Tips SOS"));
    }

    @Test
    void filterByHashtag() throws Exception {
        User author = register("Author");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Boss SOS", "boss-fight", "raid");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Build SOS", "build-help");

        // typed like a player would, with # and capitals
        String html = hub(author, get(BASE).param("tag", "#Boss-Fight"));

        assertTrue(html.contains("Boss SOS"));
        assertFalse(html.contains("Build SOS"));
        assertTrue(html.contains("value=\"#boss-fight\"")); // the filter box keeps the hashtag
    }

    @Test
    void filtersCombine() throws Exception {
        User author = register("Author");
        createPost(author, "Valorant", SosType.NEED_TEAMMATE_NOW, "Match SOS", "ranked-tips");
        createPost(author, "Valorant", SosType.SINGLE_PLAYER_TIPS, "Wrong type SOS", "ranked-tips");
        createPost(author, "Minecraft", SosType.NEED_TEAMMATE_NOW, "Wrong game SOS", "ranked-tips");
        createPost(author, "Valorant", SosType.NEED_TEAMMATE_NOW, "Wrong tag SOS", "raid");

        String html = hub(author, get(BASE)
                .param("game", "Valorant")
                .param("type", "NEED_TEAMMATE_NOW")
                .param("tag", "ranked-tips"));

        assertTrue(html.contains("Match SOS"));
        assertFalse(html.contains("Wrong type SOS"));
        assertFalse(html.contains("Wrong game SOS"));
        assertFalse(html.contains("Wrong tag SOS"));
    }

    @Test
    void noMatchesShowsMessage() throws Exception {
        User author = register("Author");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Minecraft SOS");

        mockMvc.perform(get(BASE).param("game", "Valorant").with(loginAs(author)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No SOS posts match these filters.")));
    }

    @Test
    void unknownFilterValuesAreIgnored() throws Exception {
        User author = register("Author");
        createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Minecraft SOS");

        // no error page; the bad values are ignored and every post is shown
        String html = hub(author, get(BASE)
                .param("game", "Not A Real Game")
                .param("type", "FOO")
                .param("tag", ""));

        assertTrue(html.contains("Minecraft SOS"));
        assertFalse(html.contains("Clear filters"));
    }

    @Test
    void hashtagsLinkToTheirFilter() throws Exception {
        User author = register("Author");
        SosPost post = createPost(author, "Minecraft", SosType.SINGLE_PLAYER_TIPS, "Boss SOS", "boss-fight");

        mockMvc.perform(get(BASE).with(loginAs(author)))
                .andExpect(content().string(containsString("href=\"/sos?tag=boss-fight\"")));

        mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(author)))
                .andExpect(content().string(containsString("href=\"/sos?tag=boss-fight\"")));
    }
}