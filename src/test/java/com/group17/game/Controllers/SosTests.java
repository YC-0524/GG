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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.group17.game.Models.SosPost;
import com.group17.game.Models.SosPostRepository;
import com.group17.game.Models.SosStatus;
import com.group17.game.Models.SosType;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// US 51: posting an SOS
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:sos-tests;DB_CLOSE_DELAY=-1",
    "discord.oauth.client_id=test",
    "discord.oauth.client_secret=test",
    "discord.oauth.redirect_uri=http://localhost/auth/discord/callback",
    "discord.oauth.oauth_uri=http://localhost/auth/login"
})
@AutoConfigureMockMvc
@Transactional
class SosTests {

    private static final String BASE = "/sos";

    // a valid SOS; each test changes the field it cares about
    private static final String GAME = "Minecraft";
    private static final String TYPE = "SINGLE_PLAYER_TIPS";
    private static final String TITLE = "Cannot beat the Ender Dragon";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired SosPostRepository posts;

    private User register(String name) {
        User user = new User(
                name,
                name + "@example.com",
                "a".repeat(64)
        );
        user.setRole(UserRole.USER);
        return users.saveAndFlush(user);
    }

    private RequestPostProcessor loginAs(User user) {
        return authentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        user.getId(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))
                )
        );
    }

    // null means the field isn't sent at all
    private ResultActions postSos(User user, String gameName, String type, String title,
            String details, String hashtags) throws Exception {
        MockHttpServletRequestBuilder request = post(BASE).with(csrf()).with(loginAs(user));
        if (gameName != null) request.param("gameName", gameName);
        if (type != null) request.param("type", type);
        if (title != null) request.param("title", title);
        if (details != null) request.param("details", details);
        if (hashtags != null) request.param("hashtags", hashtags);
        return mockMvc.perform(request);
    }

    private void expectError(ResultActions result, String message) throws Exception {
        result.andExpect(redirectedUrl(BASE + "/new"))
              .andExpect(flash().attribute("error", message));
        assertEquals(0, posts.count());
    }

    private SosPost createPost(User author, String title, SosType type, String details, List<String> hashtags) {
        return posts.saveAndFlush(new SosPost(author, GAME, type, title, details, hashtags));
    }

    @Test
    void playerCanPostSos() throws Exception {
        User player = register("Player");

        postSos(player, "valorant", "NEED_TEAMMATE_NOW", "  Need a duelist for ranked  ",
                "Plat 2, playing tonight.", "#Ranked-Tips #duelist, #ranked-tips")
                .andExpect(redirectedUrlPattern(BASE + "/*"))
                .andExpect(flash().attribute("success", "Your SOS has been posted."));

        List<SosPost> saved = posts.findAll();
        assertEquals(1, saved.size());

        SosPost post = saved.get(0);
        assertEquals("Valorant", post.getGameName()); // the catalogue's spelling
        assertEquals(SosType.NEED_TEAMMATE_NOW, post.getType());
        assertEquals("Need a duelist for ranked", post.getTitle());
        assertEquals("Plat 2, playing tonight.", post.getDetails());
        assertEquals(List.of("ranked-tips", "duelist"), post.getHashtags()); // lowercase, no #, no duplicates
        assertEquals(SosStatus.OPEN, post.getStatus());
        assertEquals(player.getId(), post.getAuthor().getId());
    }

    @Test
    void detailsAndHashtagsAreOptional() throws Exception {
        postSos(register("Player"), GAME, TYPE, TITLE, null, null)
                .andExpect(redirectedUrlPattern(BASE + "/*"));

        SosPost post = posts.findAll().get(0);
        assertEquals("", post.getDetails());
        assertTrue(post.getHashtags().isEmpty());
    }

    @Test
    void missingGameShowsError() throws Exception {
        User player = register("Player");
        expectError(postSos(player, null, TYPE, TITLE, null, null), "Please choose a game.");
        expectError(postSos(player, "", TYPE, TITLE, null, null), "Please choose a game.");
    }

    @Test
    void gameMustBeInCatalogue() throws Exception {
        expectError(postSos(register("Player"), "Not A Real Game", TYPE, TITLE, null, null),
                "Please choose a game from the catalogue.");
    }

    @Test
    void missingTitleShowsError() throws Exception {
        User player = register("Player");
        expectError(postSos(player, GAME, TYPE, null, null, null), "Please enter a title.");
        expectError(postSos(player, GAME, TYPE, "   ", null, null), "Please enter a title.");
    }

    @Test
    void missingTypeShowsError() throws Exception {
        expectError(postSos(register("Player"), GAME, null, TITLE, null, null),
                "Please choose what kind of help you need.");
    }

    @Test
    void unknownTypeShowsFormError() throws Exception {
        expectError(postSos(register("Player"), GAME, "FOO", TITLE, null, null),
                "Please choose what kind of help you need.");
    }

    @Test
    void titleOver80CharactersIsRejected() throws Exception {
        expectError(postSos(register("Player"), GAME, TYPE, "a".repeat(81), null, null),
                "The title can be at most 80 characters.");
    }

    @Test
    void detailsOver500CharactersAreRejected() throws Exception {
        expectError(postSos(register("Player"), GAME, TYPE, TITLE, "a".repeat(501), null),
                "The details can be at most 500 characters.");
    }

    @Test
    void maximumLengthsAreAllowed() throws Exception {
        postSos(register("Player"), GAME, TYPE, "a".repeat(80), "b".repeat(500),
                "#one #two #three #four #five")
                .andExpect(redirectedUrlPattern(BASE + "/*"));

        assertEquals(1, posts.count());
    }

    @Test
    void lineBreaksCountAsOneCharacter() throws Exception {
        // 500 characters in the browser, but 501 with the \r\n the browser sends
        String details = "a".repeat(250) + "\r\n" + "a".repeat(249);

        postSos(register("Player"), GAME, TYPE, TITLE, details, null)
                .andExpect(redirectedUrlPattern(BASE + "/*"));

        assertEquals("a".repeat(250) + "\n" + "a".repeat(249), posts.findAll().get(0).getDetails());
    }

    @Test
    void moreThanFiveHashtagsAreRejected() throws Exception {
        expectError(postSos(register("Player"), GAME, TYPE, TITLE, null, "#a #b #c #d #e #f"),
                "You can add up to 5 hashtags.");
    }

    @Test
    void invalidHashtagIsRejected() throws Exception {
        User player = register("Player");
        expectError(postSos(player, GAME, TYPE, TITLE, null, "#boss_fight"),
                "#boss_fight isn't a valid hashtag. Use letters, numbers and hyphens (up to 30 characters).");
        expectError(postSos(player, GAME, TYPE, TITLE, null, "#" + "a".repeat(31)),
                "#" + "a".repeat(31) + " isn't a valid hashtag. Use letters, numbers and hyphens (up to 30 characters).");
    }

    @Test
    void formKeepsWhatThePlayerTypedAfterAnError() throws Exception {
        User player = register("Player");

        MvcResult result = postSos(player, GAME, TYPE, "", "Some details to keep", "#raid")
                .andExpect(redirectedUrl(BASE + "/new"))
                .andReturn();

        mockMvc.perform(get(BASE + "/new").with(loginAs(player)).flashAttrs(result.getFlashMap()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Please enter a title.")))
                .andExpect(content().string(containsString("Some details to keep")))
                .andExpect(content().string(containsString("value=\"#raid\"")));
    }

    @Test
    void newSosFormListsCatalogueGamesAndTypes() throws Exception {
        mockMvc.perform(get(BASE + "/new").with(loginAs(register("Player"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<option value=\"Minecraft\"")))
                .andExpect(content().string(containsString("Single-player tips")))
                .andExpect(content().string(containsString("Multiplayer guidance")))
                .andExpect(content().string(containsString("Need a teammate now")))
                .andExpect(content().string(containsString("#boss-fight")));
    }

    @Test
    void hubShowsAllPostsNewestFirst() throws Exception {
        User player = register("Player");
        createPost(player, "Older SOS", SosType.SINGLE_PLAYER_TIPS, "", List.of());
        createPost(player, "Newer SOS", SosType.NEED_TEAMMATE_NOW, "", List.of("ranked-tips"));

        String html = mockMvc.perform(get(BASE).with(loginAs(player)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/sos\""))) // sidebar link
                .andExpect(content().string(containsString("#ranked-tips")))
                .andReturn().getResponse().getContentAsString();

        assertTrue(html.contains("Older SOS"));
        assertTrue(html.indexOf("Newer SOS") < html.indexOf("Older SOS"));
    }

    @Test
    void postPageShowsTheWholeSos() throws Exception {
        User player = register("Player");
        SosPost post = createPost(player, "Redstone help", SosType.MULTIPLAYER_GUIDANCE,
                "My door will not open", List.of("redstone"));

        mockMvc.perform(get(BASE + "/" + post.getId()).with(loginAs(player)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Redstone help")))
                .andExpect(content().string(containsString("My door will not open")))
                .andExpect(content().string(containsString("#redstone")))
                .andExpect(content().string(containsString("Multiplayer guidance")))
                .andExpect(content().string(containsString("class=\"sos-status\">Open<")));
    }

    @Test
    void unknownPostGoesBackToHub() throws Exception {
        mockMvc.perform(get(BASE + "/999999").with(loginAs(register("Player"))))
                .andExpect(redirectedUrl(BASE))
                .andExpect(flash().attribute("error", "That SOS could not be found."));
    }

    @Test
    void adminCanDeleteUserWhoPostedSos() throws Exception {
        User admin = register("Admin");
        admin.setRole(UserRole.ADMIN);
        users.saveAndFlush(admin);
        User player = register("Player");
        createPost(player, "Some SOS", SosType.SINGLE_PLAYER_TIPS, "", List.of("raid"));

        mockMvc.perform(post("/dashboard/admin/users/" + player.getId() + "/delete")
                .with(csrf())
                .with(loginAs(admin)))
                .andExpect(redirectedUrl("/dashboard/admin"));
        users.flush(); // would fail on sos_posts.author_id if a post were left

        assertEquals(0, posts.count());
        assertFalse(users.existsById(player.getId()));
    }

    @Test
    void mustBeLoggedInToPost() throws Exception {
        mockMvc.perform(post(BASE)
                .param("gameName", GAME)
                .param("type", TYPE)
                .param("title", TITLE)
                .with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertEquals(0, posts.count());
    }
}
