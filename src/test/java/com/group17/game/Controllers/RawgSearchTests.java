package com.group17.game.Controllers;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;

import org.hamcrest.Matchers;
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

import com.group17.game.Models.CatalogGameRepository;
import com.group17.game.Models.GameRequest;
import com.group17.game.Models.GameRequestRepository;
import com.group17.game.Models.RawgGame;
import com.group17.game.Models.RawgGameRepository;
import com.group17.game.Models.RawgSearchRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Utilities.RawgService;

// US 34: searching thousands of games through RAWG, with results saved in our database
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RawgSearchTests {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired RawgGameRepository rawgGames;
    @Autowired RawgSearchRepository rawgSearches;
    @Autowired CatalogGameRepository catalogGames;
    @Autowired GameRequestRepository gameRequests;

    private static final String CALL_OF_DUTY_RESULTS = """
            {"results": [
              {"id": 101, "name": "Call of Duty: Modern Warfare",
               "background_image": "https://media.rawg.io/cod.jpg",
               "genres": [{"name": "Shooter"}, {"name": "Action"}],
               "platforms": [{"platform": {"name": "PC"}}, {"platform": {"name": "PlayStation 5"}}]},
              {"id": 102, "name": "Call of Duty: Warzone", "background_image": null,
               "genres": [{"name": "Shooter"}], "platforms": []}
            ]}""";

    private static final String CALL_RESULTS = """
            {"results": [
              {"id": 101, "name": "Call of Duty: Modern Warfare", "genres": [], "platforms": []},
              {"id": 201, "name": "Call of Cthulhu", "genres": [{"name": "Adventure"}], "platforms": []}
            ]}""";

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

    private User register(String name) {
        return users.saveAndFlush(new User(name, name + "@example.com", "a".repeat(64)));
    }

    private UsernamePasswordAuthenticationToken login(User user) {
        return UsernamePasswordAuthenticationToken.authenticated(user.getId(), null,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private RawgGame savedGame(long rawgId, String name, String genres) {
        RawgGame game = new RawgGame(rawgId, name);
        game.setGenres(genres);
        game.setCoverUrl("https://media.rawg.io/" + rawgId + ".jpg");
        return rawgGames.saveAndFlush(game);
    }

    @Test
    void searchSavesRawgResultsInTheirOwnTableNotTheApprovedGameList() {
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), requestTo(Matchers.startsWith("https://api.rawg.io/api/games")))
                .andExpect(queryParam("search", "Call%20of%20Duty"))
                .andExpect(queryParam("key", "test-key"))
                .andRespond(withSuccess(CALL_OF_DUTY_RESULTS, MediaType.APPLICATION_JSON));
        long approvedBefore = catalogGames.count();

        List<RawgGame> results = service.search("Call of Duty");

        rawg.verify();
        assertEquals(List.of("Call of Duty: Modern Warfare", "Call of Duty: Warzone"),
                results.stream().map(RawgGame::getName).toList());
        RawgGame first = results.get(0);
        assertEquals("Shooter, Action", first.getGenres());
        assertEquals("PC, PlayStation 5", first.getPlatforms());
        assertEquals("https://media.rawg.io/cod.jpg", first.getCoverUrl());
        // search results never become approved games
        assertEquals(approvedBefore, catalogGames.count());
    }

    @Test
    void repeatSearchesUseSavedResultsButNewSearchesStillAskRawg() {
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Call%20of%20Duty"))
                .andRespond(withSuccess(CALL_OF_DUTY_RESULTS, MediaType.APPLICATION_JSON));
        rawg.expect(once(), queryParam("search", "Call"))
                .andRespond(withSuccess(CALL_RESULTS, MediaType.APPLICATION_JSON));

        service.search("Call of Duty");
        // same search again (any case or spacing): answered from our database, no second RAWG call
        service.search("  call of duty ");
        // "Call" matches saved games, but it hasn't been sent to RAWG yet, so RAWG is asked
        List<RawgGame> results = service.search("Call");

        rawg.verify();
        assertTrue(results.stream().anyMatch(game -> game.getName().equals("Call of Cthulhu")));
        // the game RAWG returned twice is saved once
        assertEquals(1, rawgGames.findAll().stream().filter(game -> game.getRawgId() == 101).count());
    }

    @Test
    void whenRawgFailsSavedResultsAreShownAndTheNextSearchTriesAgain() {
        savedGame(101, "Call of Duty: Modern Warfare", "Shooter");
        RawgService service = serviceWithKey();
        MockRestServiceServer rawg = fakeRawg(service);
        rawg.expect(once(), queryParam("search", "Call")).andRespond(withServerError());
        rawg.expect(once(), queryParam("search", "Call"))
                .andRespond(withSuccess(CALL_RESULTS, MediaType.APPLICATION_JSON));

        List<RawgGame> results = service.search("Call");
        assertEquals(List.of("Call of Duty: Modern Warfare"), results.stream().map(RawgGame::getName).toList());
        assertTrue(rawgSearches.findByQuery("call").isEmpty());

        service.search("Call");
        rawg.verify();
        assertTrue(rawgSearches.findByQuery("call").isPresent());
    }

    @Test
    void withoutAnApiKeyOnlySavedResultsAreShown() {
        savedGame(301, "Hollow Knight", "Action, Platformer");
        // no fake server is bound: a call to RAWG would fail the test

        List<RawgGame> results = new RawgService(rawgGames, rawgSearches).search("hollow");

        assertEquals(List.of("Hollow Knight"), results.stream().map(RawgGame::getName).toList());
    }

    @Test
    void gameNotFoundPageListsRawgGamesWithARequestLink() throws Exception {
        User player = register("RawgPlayer");
        savedGame(301, "Hollow Knight", "Action, Platformer");
        savedGame(302, "Hollow Knight: Silksong", "Action");
        gameRequests.saveAndFlush(new GameRequest("Hollow Knight: Silksong", "Action", "Solo", 1, 1, "",
                player.getId(), player.getUsername()));

        mockMvc.perform(get("/search").param("game", "Hollow").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(view().name("gameNotFound"))
                .andExpect(content().string(containsString("Hollow Knight")))
                .andExpect(content().string(containsString("Action, Platformer")))
                .andExpect(content().string(containsString("https://media.rawg.io/301.jpg")))
                .andExpect(content().string(containsString("gameName=Hollow%20Knight&amp;from=search")))
                // already requested, so no second request link for Silksong
                .andExpect(content().string(not(containsString("gameName=Hollow%20Knight:%20Silksong"))))
                .andExpect(content().string(containsString("Already requested")))
                .andExpect(content().string(containsString("Data from RAWG")));
    }

    @Test
    void rawgGameAlreadyInOurListLinksToItsGamePage() throws Exception {
        User player = register("RawgPlayerTwo");
        savedGame(401, "Valorant", "Shooter");

        mockMvc.perform(get("/search").param("game", "Valo").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(view().name("gameNotFound"))
                .andExpect(content().string(containsString("href=\"/search/valorant\"")))
                .andExpect(content().string(not(containsString("gameName=Valorant&amp;"))));
    }

    @Test
    void searchPageCreditsRawg() throws Exception {
        User player = register("RawgPlayerThree");

        mockMvc.perform(get("/search").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Data from RAWG")))
                .andExpect(content().string(containsString("id=\"rawg-group\"")))
                .andExpect(content().string(containsString("id=\"game-rawg-link\"")));
    }

    // RAWG games in the search dropdown while typing

    @Test
    void dropdownListsRawgGamesAsJson() throws Exception {
        User player = register("RawgPlayerFour");
        savedGame(501, "Call of Duty: Modern Warfare", "Shooter, Action");
        savedGame(502, "Call of Cthulhu", "Adventure");
        gameRequests.saveAndFlush(new GameRequest("Call of Cthulhu", "Adventure", "Solo", 1, 1, "",
                player.getId(), player.getUsername()));

        mockMvc.perform(get("/search/rawg").param("q", "Call").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Call of Cthulhu"))
                .andExpect(jsonPath("$[0].requestPending").value(true))
                .andExpect(jsonPath("$[1].name").value("Call of Duty: Modern Warfare"))
                .andExpect(jsonPath("$[1].coverUrl").value("https://media.rawg.io/501.jpg"))
                .andExpect(jsonPath("$[1].genres").value("Shooter, Action"))
                .andExpect(jsonPath("$[1].requestPending").value(false));
    }

    @Test
    void dropdownLeavesOutGamesAlreadyInOurList() throws Exception {
        User player = register("RawgPlayerFive");
        savedGame(601, "Valorant", "Shooter");
        savedGame(602, "Valorant Mobile", "Shooter");

        // "Valorant" is already in the dropdown's own list, so only the other game comes back
        mockMvc.perform(get("/search/rawg").param("q", "Valorant").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Valorant Mobile"));
    }

    @Test
    void dropdownIgnoresSearchesShorterThanThreeLetters() throws Exception {
        User player = register("RawgPlayerSix");
        savedGame(701, "Call of Duty", "Shooter");

        mockMvc.perform(get("/search/rawg").param("q", " Ca ").with(authentication(login(player))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void dropdownNeedsALogin() throws Exception {
        mockMvc.perform(get("/search/rawg").param("q", "Call"))
                .andExpect(status().is3xxRedirection());
    }
}
