package com.group17.game.Controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.ModelAndView;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import com.group17.game.Helpers;
import com.group17.game.DTOs.PlayerCard;
import com.group17.game.DTOs.MatchViews.LikeResult;
import com.group17.game.Models.ChatMessageRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserReport;
import com.group17.game.Models.UserReportRepository;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;
import com.group17.game.Utilities.MatchService;

import jakarta.transaction.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
public class ReportTests {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserReportRepository reportRepository;

    @Autowired
    private MatchService matchService;

    @Autowired
    private ChatMessageRepository messageRepository;

    @Autowired
    MockMvc mockMvc;

    @Test
    @Transactional
    void testValidReport() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        User reported = Helpers.generateRandomValidTestUser();
        userRepository.save(reported);
        assertTrue(userRepository.existsById(reported.getId()));

        mockMvc.perform(post("/report/user")
                .param("reportedUserID", String.valueOf(reported.getId()))
                .param("reason", "cheating")
                .param("description", "He was cheating in Valorant")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?message=Report submitted"));

        assertTrue(reportRepository.findByUser_IdAndReportedUser_Id(user.getId(), reported.getId())
                .isPresent());
    }

    @Test
    @Transactional
    void testNoLoginReport() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        User reported = Helpers.generateRandomValidTestUser();
        userRepository.save(reported);
        assertTrue(userRepository.existsById(reported.getId()));

        mockMvc.perform(post("/report/user")
                .param("reportedUserID", String.valueOf(reported.getId()))
                .param("reason", "cheating")
                .param("description", "A")
                .with(authentication(null))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(
                        "/auth/login"));

        assertTrue(reportRepository.findByUser_IdAndReportedUser_Id(user.getId(), reported.getId()).isEmpty());
    }

    @Test
    @Transactional
    void testSelfReport() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        mockMvc.perform(post("/report/user")
                .param("reportedUserID", String.valueOf(user.getId()))
                .param("reason", "cheating")
                .param("description", "ABCDEF")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?error=You can't report yourself"));

        assertTrue(reportRepository.findByUser_IdAndReportedUser_Id(user.getId(), user.getId()).isEmpty());
    }

    @Test
    @Transactional
    void testInvalidReasonReport() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        User reported = Helpers.generateRandomValidTestUser();
        userRepository.save(reported);
        assertTrue(userRepository.existsById(reported.getId()));

        mockMvc.perform(post("/report/user")
                .param("reportedUserID", String.valueOf(reported.getId()))
                .param("reason", "fake")
                .param("description", "ABCDEF")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?error=Invalid report reason"));

        assertTrue(reportRepository.findByUser_IdAndReportedUser_Id(user.getId(), reported.getId()).isEmpty());
    }

    @Test
    @Transactional
    void testNoUserReport() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        mockMvc.perform(post("/report/user")
                .param("reportedUserID", String.valueOf(123456))
                .param("reason", "cheating")
                .param("description", "ABCDEF")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?error=Must report an actual user"));

        assertTrue(reportRepository.findByUser_IdAndReportedUser_Id(user.getId(), 123456L).isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    @Transactional
    void testBlocking() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        user.updateAge(25, true);
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        User toBlock = Helpers.generateRandomValidTestUser();
        toBlock.updateAge(25, true);
        userRepository.save(toBlock);
        assertTrue(userRepository.existsById(toBlock.getId()));

        // test matches
        LikeResult likeResult = matchService.createMatch(user, toBlock);

        matchService.sendMessage(likeResult.matchId(), toBlock.getId(), "TEST");
        assertTrue(matchService.activeMatches(user.getId()).size() == 1);
        assertTrue(matchService.activeMatches(toBlock.getId()).size() == 1);
        assertTrue(messageRepository.findByPlayerMatchIdOrderByCreatedAtAscIdAsc(likeResult.matchId()).size() == 1);

        mockMvc.perform(post("/profile/" + toBlock.getId() + "/block")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?message=Blocked " + toBlock.getUsername()));

        userRepository.saveAndFlush(user);

        assertTrue(matchService.activeMatches(user.getId()).size() == 0);
        assertTrue(matchService.activeMatches(toBlock.getId()).size() == 0);
        assertTrue(messageRepository.findByPlayerMatchIdOrderByCreatedAtAscIdAsc(likeResult.matchId()).size() == 0);

        // Blocked shouldn't see user's profile
        mockMvc.perform(get("/profile/" + user.getId())
                .with(authentication(Helpers.login(toBlock)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));

        var result = mockMvc.perform(get("/dashboard")
                .with(authentication(Helpers.login(toBlock))))
                .andExpect(status().isOk()).andExpect(view().name("dashboard"))
                .andExpect(model().attributeExists("user"))
                .andReturn();
        Object cards = result.getModelAndView().getModel().get("players");
        assertInstanceOf(List.class, cards);
        List<PlayerCard> players = (List<PlayerCard>) cards;
        // no other users exist and we have blocked the only other one
        assertEquals(0, players.size());

        // Unblock
        mockMvc.perform(post("/profile/" + toBlock.getId() + "/unblock")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile/" + user.getId() + "?message=Unblocked " + toBlock.getUsername()));

        // Should now see user
        mockMvc.perform(get("/profile/" + user.getId())
                .with(authentication(Helpers.login(toBlock)))
                .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andExpect(view().name("profile"));
    }

    @Test
    @Transactional
    void testSelfBlocking() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        mockMvc.perform(post("/profile/" + user.getId() + "/block")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?error=Can't block yourself"));
    }

    @Test
    @Transactional
    void testInvalidUserBlocking() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        mockMvc.perform(post("/profile/" + 123456L + "/block")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?error=Must block an actual user"));
    }

    @Test
    @Transactional
    void testSpamReports() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        User reported = Helpers.generateRandomValidTestUser();
        userRepository.save(reported);
        assertTrue(userRepository.existsById(reported.getId()));

        mockMvc.perform(post("/report/user")
                .param("reportedUserID", String.valueOf(reported.getId()))
                .param("reason", "cheating")
                .param("description", "He was cheating in Valorant")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?message=Report submitted"));

        assertTrue(reportRepository.findByUser_IdAndReportedUser_Id(user.getId(), reported.getId())
                .isPresent());

        mockMvc.perform(post("/report/user")
                .param("reportedUserID", String.valueOf(reported.getId()))
                .param("reason", "cheating")
                .param("description", "He was cheating in Valorant")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?error=You already reported this user"));
    }

    @Test
    @Transactional
    void testModeratorReportPageAsUser() throws Exception {
        User user = Helpers.generateRandomValidTestUser();
        user.setRole(UserRole.USER);
        userRepository.save(user);
        assertTrue(userRepository.existsById(user.getId()));

        // we shouldnt be able to access the report review page
        mockMvc.perform(get("/report/review")
                .with(authentication(Helpers.login(user)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }

    @SuppressWarnings("unchecked")
    @Test
    @Transactional
    void testModeratorReportPageAsModerator() throws Exception {
        User moderator = Helpers.generateRandomValidTestUser();
        moderator.setRole(UserRole.MODERATOR);
        userRepository.save(moderator);
        assertTrue(userRepository.existsById(moderator.getId()));

        // create a test report
        User reportableUser = Helpers.generateRandomValidTestUser();
        userRepository.save(reportableUser);
        assertTrue(userRepository.existsById(reportableUser.getId()));

        UserReport report = new UserReport(moderator, reportableUser, "cheating", "Bro's hacking");
        reportRepository.save(report);
        assertTrue(reportRepository.existsById(report.getId()));

        MvcResult result = mockMvc.perform(get("/report/review")
                .with(authentication(Helpers.login(moderator)))
                .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andExpect(view().name("reports"))
                .andReturn();

        ModelAndView mav = result.getModelAndView();
        assertNotNull(mav);
        Map<String, Object> model = mav.getModel();

        assertTrue(model.containsKey("reports"));
        List<UserReport> reports = (List<UserReport>) model.get("reports");
        assertTrue(reports.size() >= 1);

        mockMvc.perform(post("/report/resolve/" + report.getId())
                .with(authentication(Helpers.login(moderator)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/report/review"))
                .andReturn();

        result = mockMvc.perform(get("/report/review")
                .with(authentication(Helpers.login(moderator)))
                .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andExpect(view().name("reports"))
                .andReturn();

        mav = result.getModelAndView();
        model = mav.getModel();
        assertTrue(model.containsKey("reports"));
        reports = (List<UserReport>) model.get("reports");
        assertTrue(reports.size() == 0); // not displayed on page
        assertTrue(reportRepository.existsById(report.getId())); // should still exist
    }

    @Test
    @Transactional
    void adminCanDeleteUserWhoFiledAReport() throws Exception {
        User admin = Helpers.generateRandomValidTestUser();
        admin.setRole(UserRole.ADMIN);
        userRepository.save(admin);

        User reporter = Helpers.generateRandomValidTestUser();
        userRepository.save(reporter);

        User reported = Helpers.generateRandomValidTestUser();
        userRepository.save(reported);

        reportRepository.save(new UserReport(reporter, reported, "cheating", "Bro's hacking"));

        mockMvc.perform(post("/dashboard/admin/users/" + reporter.getId() + "/delete")
                .with(authentication(Helpers.login(admin)))
                .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard/admin"));
        userRepository.flush();

        assertFalse(userRepository.existsById(reporter.getId()));
        assertTrue(reportRepository.findByUser_IdAndReportedUser_Id(reporter.getId(), reported.getId()).isEmpty());
    }
}
