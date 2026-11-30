package com.group17.game.Controllers;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.hamcrest.Matchers;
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

import com.group17.game.Models.AgeRange;
import com.group17.game.Models.PlayerMatch;
import com.group17.game.Models.PlayerMatchRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;

import jakarta.persistence.EntityManager;

// Liking a player from their profile (Search Users / Search Games), and the Chats tab
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProfileLikeTests {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired PlayerMatchRepository matches;
    @Autowired EntityManager entityManager;

    private User register(String name, AgeRange ageRange) {
        User user = new User(name, name + "@example.com", "a".repeat(64));
        user.setAgeRange(ageRange);
        return users.saveAndFlush(user);
    }

    private User register(String name) {
        return register(name, AgeRange.AGE_18_24);
    }

    private RequestPostProcessor loginAs(User user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
    }

    private ResultActions viewProfile(User viewer, User profile) throws Exception {
        ResultActions result = mockMvc.perform(get("/profile/" + profile.getId()).with(loginAs(viewer)))
                .andExpect(status().isOk());
        // the profile page blanks the shown player's email and password on its copy;
        // forget that copy so the next request in this test doesn't try to save it
        entityManager.clear();
        return result;
    }

    private void like(User sender, User target) throws Exception {
        mockMvc.perform(post("/dashboard/players/" + target.getId() + "/like")
                .with(csrf()).with(loginAs(sender)))
                .andExpect(status().isOk());
    }

    private PlayerMatch matchOf(User first, User second) {
        return matches.findByUserAIdAndUserBId(Math.min(first.getId(), second.getId()),
                Math.max(first.getId(), second.getId())).orElseThrow();
    }

    @Test
    void anotherPlayersProfileShowsTheLikeButton() throws Exception {
        User viewer = register("likeViewerOne");
        User other = register("likeOtherOne");

        viewProfile(viewer, other)
                .andExpect(model().attribute("likeState", "like"))
                .andExpect(content().string(containsString("id=\"profile-like-button\"")))
                .andExpect(content().string(containsString("id=\"match-dialog\"")));
    }

    @Test
    void ownProfileHasNoLikeButton() throws Exception {
        User viewer = register("likeViewerTwo");

        viewProfile(viewer, viewer)
                .andExpect(model().attribute("likeState", Matchers.nullValue()))
                .andExpect(content().string(not(containsString("profile-like-button"))));
    }

    @Test
    void afterLikingTheProfileShowsLiked() throws Exception {
        User viewer = register("likeViewerFour");
        User other = register("likeOtherFour");
        like(viewer, other);

        viewProfile(viewer, other)
                .andExpect(model().attribute("likeState", "liked"))
                .andExpect(content().string(not(containsString("id=\"match-dialog\""))));
        // a one-sided like shows nothing different to the other player
        viewProfile(other, viewer).andExpect(model().attribute("likeState", "like"));
    }

    @Test
    void likingBackFromAProfileMakesAMatchAndLinksToTheChat() throws Exception {
        User viewer = register("likeViewerFive");
        User other = register("likeOtherFive");
        like(other, viewer);

        mockMvc.perform(post("/dashboard/players/" + other.getId() + "/like")
                .with(csrf()).with(loginAs(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matched").value(true));

        PlayerMatch match = matchOf(viewer, other);
        viewProfile(viewer, other)
                .andExpect(model().attribute("likeState", "matched"))
                .andExpect(model().attribute("matchId", match.getId()))
                .andExpect(content().string(containsString("/matches/" + match.getId())));
        viewProfile(other, viewer).andExpect(model().attribute("likeState", "matched"));
    }

    @Test
    void noLikeButtonAfterUnmatching() throws Exception {
        User viewer = register("likeViewerSix");
        User other = register("likeOtherSix");
        like(viewer, other);
        like(other, viewer);
        PlayerMatch match = matchOf(viewer, other);

        mockMvc.perform(post("/matches/" + match.getId() + "/unmatch").with(csrf()).with(loginAs(other)));

        viewProfile(viewer, other).andExpect(model().attribute("likeState", Matchers.nullValue()));
    }

    @Test
    void teensAndAdultsCannotLikeEachOtherFromProfiles() throws Exception {
        User teen = register("likeTeenSeven", AgeRange.TEEN);
        User adult = register("likeAdultSeven", AgeRange.AGE_25_34);
        User noAge = register("likeNoAgeSeven", null);

        viewProfile(teen, adult).andExpect(model().attribute("likeState", Matchers.nullValue()));
        viewProfile(adult, teen).andExpect(model().attribute("likeState", Matchers.nullValue()));
        viewProfile(noAge, adult).andExpect(model().attribute("likeState", Matchers.nullValue()));
    }

    @Test
    void sideNavigationSaysChats() throws Exception {
        User viewer = register("likeViewerEight");

        mockMvc.perform(get("/matches").with(loginAs(viewer)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span>Chats</span>")))
                .andExpect(content().string(containsString("<h1>Chats</h1>")))
                .andExpect(content().string(not(containsString("<span>Matches</span>"))));
    }
}
