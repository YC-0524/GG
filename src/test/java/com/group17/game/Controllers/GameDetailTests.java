package com.group17.game.Controllers;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import com.group17.game.Models.RawgGame;
import com.group17.game.Models.RawgGameRepository;
import com.group17.game.Models.RawgSearchRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Utilities.GameCatalog;
import com.group17.game.Utilities.RawgService;

// US 35: a game's page (/search/{slug}) shows its cover, genres and platforms from RAWG,
// read from our saved copy so the page still loads when RAWG is down.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GameDetailTests {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired RawgGameRepository rawgGames;
    @Autowired RawgSearchRepository rawgSearches;

    private User register(String name) {
        return users.saveAndFlush(new User(name, name + "@example.com", "a".repeat(64)));
    }

    private UsernamePasswordAuthenticationToken login(User user) {
        return UsernamePasswordAuthenticationToken.authenticated(user.getId(), null,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private RawgGame saveValorantFromRawg() {
        RawgGame game = new RawgGame(1L, "Valorant");
        game.setCoverUrl("https://media.rawg.io/valorant.jpg");
        game.setGenres("Shooter, Action");
        game.setPlatforms("PC");
        return rawgGames.saveAndFlush(game);
    }

    // A RawgService with an API key whose RAWG calls go to a fake server instead of the internet
    private RawgService serviceWithKey() {
        RawgService service = new RawgService(rawgGames, rawgSearches);
        ReflectionTestUtils.setField(service, "apiKey", "test-key");
        return service;
    }

    private MockRestServiceServer fakeRawg(RawgService service) {
        RestTemplate restTemplate = (RestTemplate) ReflectionTestUtils.getField(service, "restTemplate");
        return MockRestServiceServer.bindTo(restTemplate).build();
    }

    @Test
    void gamePageShowsCoverGenresAndPlatforms() throws Exception {
        User player = register("DetailPlayerOne");
        saveValorantFromRawg();

        mockMvc.perform(get("/search/valorant").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(model().attribute("genres", List.of("Shooter", "Action")))
                .andExpect(content().string(containsString("https://media.rawg.io/valorant.jpg")))
                .andExpect(content().string(containsString(">Shooter<")))
                .andExpect(content().string(containsString(">PC<")))
                .andExpect(content().string(containsString("Data from RAWG")));
    }

    @Test
    void gameWithoutRawgDataStillLoadsWithOurOwnGenres() throws Exception {
        // The API key is empty in tests, so RAWG can't be reached
        User player = register("DetailPlayerTwo");

        mockMvc.perform(get("/search/minecraft").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(model().attribute("genres", GameCatalog.genres("Minecraft")))
                .andExpect(model().attribute("coverUrl", (Object) null))
                .andExpect(content().string(not(containsString("game-page-cover"))))
                .andExpect(content().string(not(containsString("Data from RAWG"))));
    }

    @Test
    void savedDetailsAreUsedWithoutAskingRawg() {
        saveValorantFromRawg();
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        // no requests expected

        Optional<RawgGame> details = service.details("valorant");

        rawg.verify();
        assertEquals("https://media.rawg.io/valorant.jpg", details.orElseThrow().getCoverUrl());
    }

    @Test
    void missingDetailsAreFetchedFromRawgOnce() {
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Overwatch%202"))
                .andRespond(withSuccess("""
                        {"results": [{"id": 7, "name": "Overwatch 2",
                          "background_image": "https://media.rawg.io/ow2.jpg",
                          "genres": [{"name": "Shooter"}],
                          "platforms": [{"platform": {"name": "PC"}}]}]}""", MediaType.APPLICATION_JSON));

        Optional<RawgGame> first = service.details("Overwatch 2");
        Optional<RawgGame> second = service.details("Overwatch 2");

        rawg.verify();
        assertEquals("PC", first.orElseThrow().getPlatforms());
        assertTrue(second.isPresent());
    }

    @Test
    void whenRawgIsDownTheDetailsAreJustMissing() {
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Minecraft")).andRespond(withServerError());

        Optional<RawgGame> details = service.details("Minecraft");

        rawg.verify();
        assertTrue(details.isEmpty());
    }

    @Test
    void loggedOutUserIsSentToLogin() throws Exception {
        mockMvc.perform(get("/search/valorant"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/auth/login")));
    }
}
