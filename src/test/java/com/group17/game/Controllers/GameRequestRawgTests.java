package com.group17.game.Controllers;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import com.group17.game.Models.GameRequest;
import com.group17.game.Models.GameRequestRepository;
import com.group17.game.Models.RawgGameRepository;
import com.group17.game.Models.RawgSearchRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;
import com.group17.game.Utilities.RawgService;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:game-request-rawg-tests;DB_CLOSE_DELAY=-1",
        "discord.oauth.client_id=test",
        "discord.oauth.client_secret=test",
        "discord.oauth.redirect_uri=http://localhost/auth/discord/callback",
        "discord.oauth.oauth_uri=http://localhost/auth/login"
})
@AutoConfigureMockMvc
@Transactional
class GameRequestRawgTests {
    private static final String BASE = "/game-requests";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired GameRequestRepository requests;
    @Autowired RawgGameRepository rawgGames;
    @Autowired RawgSearchRepository rawgSearches;
    @Autowired RawgService rawgService;

    private RawgService serviceWithKey() {
        ReflectionTestUtils.setField(rawgService, "apiKey", "test-key");
        return rawgService;
    }

    private MockRestServiceServer fakeRawg(RawgService service) {
        RestTemplate restTemplate = (RestTemplate) ReflectionTestUtils.getField(service, "restTemplate");
        return MockRestServiceServer.bindTo(restTemplate).build();
    }

    private User register(String name, UserRole role) {
        User user = new User(name, name + "@example.com", "a".repeat(64));
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private RequestPostProcessor loginAs(User user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
    }

    private void submitRequest(User player, String gameName) throws Exception {
        mockMvc.perform(post(BASE)
                .param("gameName", gameName)
                .param("genre", "Adventure")
                .param("gameMode", "Solo")
                .with(csrf())
                .with(loginAs(player)))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void requestFormSuggestionsReturnMatchingRawgTitles() throws Exception {
        User player = register("SuggestionPlayer", UserRole.USER);
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Hollow%20Knight"))
                .andRespond(withSuccess("""
                        {"results": [{"id": 8001, "name": "Hollow Knight", "genres": [], "platforms": []}]}
                        """, MediaType.APPLICATION_JSON));

        mockMvc.perform(get(BASE + "/suggestions").param("q", "Hollow Knight").with(loginAs(player)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0]").value("Hollow Knight"));

        rawg.verify();
    }

    @Test
    void requestWithNoRawgMatchIsFlaggedForModerators() throws Exception {
        User player = register("FlaggedPlayer", UserRole.USER);
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Unreal%20Tournament"))
                .andRespond(withSuccess("""
                        {"results": [{"id": 8002, "name": "Completely Different Game", "genres": [], "platforms": []}]}
                        """, MediaType.APPLICATION_JSON));

        submitRequest(player, "Unreal Tournament");

        rawg.verify();
        GameRequest request = requests.findByStatusOrderByCreatedAtDesc(
                com.group17.game.Models.RequestStatus.PENDING).get(0);
        assertTrue(request.isNotFoundInRawg());
    }

    @Test
    void requestWithRawgMatchIsNotFlagged() throws Exception {
        User player = register("MatchedPlayer", UserRole.USER);
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Hollow%20Knight"))
                .andRespond(withSuccess("""
                        {"results": [{"id": 8003, "name": "Hollow Knight", "genres": [], "platforms": []}]}
                        """, MediaType.APPLICATION_JSON));

        submitRequest(player, "Hollow Knight");

        rawg.verify();
        GameRequest request = requests.findByStatusOrderByCreatedAtDesc(
                com.group17.game.Models.RequestStatus.PENDING).get(0);
        assertFalse(request.isNotFoundInRawg());
    }

    @Test
    void rawgOutageDoesNotFlagGameRequest() throws Exception {
        User player = register("OutagePlayer", UserRole.USER);
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Elden%20Ring")).andRespond(withServerError());

        submitRequest(player, "Elden Ring");

        rawg.verify();
        GameRequest request = requests.findByStatusOrderByCreatedAtDesc(
                com.group17.game.Models.RequestStatus.PENDING).get(0);
        assertFalse(request.isNotFoundInRawg());
    }

    @Test
    void moderatorQueueShowsNotFoundBadgeForFlaggedRequest() throws Exception {
        User moderator = register("BadgeModerator", UserRole.MODERATOR);
        GameRequest request = new GameRequest("Unknown Game", "Adventure", "Solo", 1, 1, "",
                moderator.getId(), moderator.getUsername());
        request.setNotFoundInRawg(true);
        requests.saveAndFlush(request);

        mockMvc.perform(get("/dashboard/moderator").with(loginAs(moderator)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Not found in RAWG")))
                .andExpect(content().string(containsString("Unknown Game")));
    }
}
