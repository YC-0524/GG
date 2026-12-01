package com.group17.game.Controllers;

import java.time.LocalDate;
import java.util.List;

import com.group17.game.Models.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.client.RestClient;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:setup", "discord.oauth.client_id=test",
        "discord.oauth.client_secret=test", "discord.oauth.redirect_uri=http://localhost/callback",
        "discord.oauth.oauth_uri=http://localhost/login"})
@AutoConfigureMockMvc
class PlayerSetupTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ProfileTagRepository tags;

    private User player(String name) {
        return users.saveAndFlush(new User(name, name + "@example.com", "a".repeat(64)));
    }

    private RequestPostProcessor login(User user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(user.getId(), null, List.of()));
    }

    private String birthday(int age) {
        return LocalDate.now().minusYears(age).toString();
    }

    @Test
    void discordLoginPromptsExistingPlayerUntilSetupIsSaved() throws Exception {
        User user = player("DiscordPlayer");
        user.updateBirthDate(LocalDate.now().minusYears(21), false);
        users.saveAndFlush(user);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer discord = MockRestServiceServer.bindTo(builder).build();
        discord.expect(twice(), requestTo("https://discord.com/api/v10/oauth2/token"))
                .andRespond(withSuccess("""
                        {"access_token":"test-token"}
                        """, MediaType.APPLICATION_JSON));
        discord.expect(twice(), requestTo("https://discord.com/api/users/@me"))
                .andRespond(withSuccess("""
                        {"id":"42","username":"DiscordPlayer","email":"DiscordPlayer@example.com"}
                        """, MediaType.APPLICATION_JSON));
        RestClient client = builder.build();

        try (var restClient = mockStatic(RestClient.class)) {
            restClient.when(RestClient::create).thenReturn(client);
            var firstLogin = mvc.perform(get("/auth/discord/callback").param("code", "first-code"))
                    .andExpect(redirectedUrl("/player-setup"))
                    .andExpect(authenticated())
                    .andReturn();
            var session = (MockHttpSession) firstLogin.getRequest().getSession(false);
            mvc.perform(get("/player-setup").session(session))
                    .andExpect(content().string(containsString("value=\"" + birthday(21) + "\"")));
            mvc.perform(post("/player-setup").session(session).with(csrf()).param("birthDate", birthday(21)))
                    .andExpect(redirectedUrl("/dashboard"));
            mvc.perform(get("/auth/discord/callback").param("code", "second-code"))
                    .andExpect(redirectedUrl("/dashboard"))
                    .andExpect(authenticated());
        }
        discord.verify();
    }

    @Test
    void setupThenEditFromProfile() throws Exception {
        User user = player("Player");
        tags.save(new ProfileTag(user.getId(), "FPS", ProfileTagType.GENRE));
        mvc.perform(get("/player-setup").with(login(user))).andExpect(status().isOk())
                .andExpect(content().string(not(matchesPattern("(?s).*<input[^>]*name=\"hideAge\"[^>]*checked[^>]*>.*"))));
        mvc.perform(post("/player-setup").with(login(user)).with(csrf()).param("birthDate", birthday(13))
                        .param("_hideAge", "on").param("region", "ASIA").param("mic", "Mic")
                        .param("schedule", "Early Bird", "Evening"))
                .andExpect(redirectedUrl("/dashboard"));
        user = users.findById(user.getId()).orElseThrow();
        assertEquals(AgeRange.TEEN, user.getAgeRange());
        assertEquals(Region.ASIA, user.getRegion());
        assertTrue(user.isAgePublic());
        mvc.perform(get("/player-setup").param("edit", "true").with(login(user)))
                .andExpect(content().string(containsString("Save changes")))
                .andExpect(content().string(not(containsString("profileConsent"))))
                .andExpect(content().string(containsString("value=\"" + birthday(13) + "\"")));
        User other = player("Other");
        other.updateAge(17, true);
        users.save(other);
        mvc.perform(get("/dashboard").with(login(other)).param("minAge", "13").param("maxAge", "13")
                        .param("region", "ASIA").param("mic", "Mic").param("playTime", "Morning"))
                .andExpect(model().attribute("players", hasItem(hasProperty("id", is(user.getId())))));
        mvc.perform(get("/profile/" + user.getId()).with(login(other)))
                .andExpect(content().string(containsString("Age: 13")))
                .andExpect(content().string(not(containsString(birthday(13)))))
                .andExpect(content().string(not(containsString("Edit player profile"))));
        mvc.perform(post("/player-setup").with(login(user)).with(csrf()).param("birthDate", birthday(14))
                        .param("edit", "true").param("hideAge", "true").param("mic", "No Mic"))
                .andExpect(redirectedUrl("/profile/me"));
        user = users.findById(user.getId()).orElseThrow();
        assertFalse(user.isAgePublic());
        mvc.perform(get("/player-setup").param("edit", "true").with(login(user)))
                .andExpect(content().string(matchesPattern("(?s).*<input[^>]*name=\"hideAge\"[^>]*checked[^>]*>.*")));
        mvc.perform(get("/profile/" + user.getId()).with(login(user)))
                .andExpect(content().string(not(containsString("Age: 14"))));
        mvc.perform(get("/dashboard").with(login(user)))
                .andExpect(model().attribute("players", hasItem(hasProperty("id", is(other.getId())))));
        mvc.perform(post("/dashboard/players/" + user.getId() + "/like").with(login(other)).with(csrf()))
                .andExpect(status().isOk());
        mvc.perform(post("/dashboard/players/" + other.getId() + "/like").with(login(user)).with(csrf()))
                .andExpect(jsonPath("$.matched").value(true));
        assertFalse(user.needsPlayerSetup());
        assertNull(user.getRegion());
        assertEquals(List.of("FPS", "No Mic"), tags.findAllByUserId(user.getId()).stream()
                .map(ProfileTag::getTag).sorted().toList());
        mvc.perform(get("/profile/" + user.getId()).with(login(other)))
                .andExpect(content().string(not(containsString("Age: 14"))));
    }

    @Test
    void eighteenthBirthdayChangesProfileAgeAndMatchGroup() throws Exception {
        LocalDate cutoff = LocalDate.now().minusYears(18);
        User adult = player("BirthdayToday");
        adult.updateBirthDate(cutoff, false);
        User minor = player("BirthdayTomorrow");
        minor.updateBirthDate(cutoff.plusDays(1), false);
        User viewer = player("AdultViewer");
        viewer.updateBirthDate(cutoff.minusYears(3), false);
        users.saveAll(List.of(adult, minor, viewer));

        assertEquals(18, adult.getAge());
        assertEquals(17, minor.getAge());
        mvc.perform(post("/dashboard/players/" + minor.getId() + "/like").with(login(adult)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/dashboard").with(login(viewer)))
                .andExpect(model().attribute("players", hasItem(hasProperty("id", is(adult.getId())))))
                .andExpect(model().attribute("players", not(hasItem(hasProperty("id", is(minor.getId()))))));
        mvc.perform(get("/dashboard").with(login(viewer)).param("minAge", "18").param("maxAge", "18"))
                .andExpect(model().attribute("players", not(hasItem(hasProperty("id", is(adult.getId()))))));
    }

    @Test
    void invalidInputDoesNotPartiallySave() throws Exception {
        User user = player("Invalid");
        for (String date : List.of(LocalDate.now().minusYears(13).plusDays(1).toString(), birthday(121), "invalid", "")) {
            mvc.perform(post("/player-setup").with(login(user)).with(csrf()).param("birthDate", date))
                    .andExpect(model().attributeHasFieldErrors("settings", "birthDate"));
        }
        mvc.perform(post("/player-setup").with(login(user)).with(csrf()).param("birthDate", birthday(18))
                        .param("schedule", "invalid").param("mic", "invalid"))
                .andExpect(model().attributeHasFieldErrors("settings", "schedule", "mic"));
        assertNull(user.getAge());
    }
}
