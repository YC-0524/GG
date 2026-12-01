package com.group17.game.Controllers;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

import com.group17.game.Models.GameEntryRepository;
import com.group17.game.Models.LoginConnectionRepository;
import com.group17.game.Models.PlayerLikeRepository;
import com.group17.game.Models.RequestStatus;
import com.group17.game.Models.SosPostRepository;
import com.group17.game.Models.SosReply;
import com.group17.game.Models.SosReplyRepository;
import com.group17.game.Models.SosReportRepository;
import com.group17.game.Models.SosStatus;
import com.group17.game.Models.SuspensionRequest;
import com.group17.game.Models.SuspensionRequestRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserReportRepository;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;
import com.group17.game.Models.UserStatus;
import com.group17.game.Utilities.AccessService;
import com.group17.game.Utilities.GroupChatService;
import com.group17.game.Utilities.MatchService;

@Controller
@RequestMapping("/dashboard/admin")
public class AdminController {
    private final UserRepository userRepository;
    private final SuspensionRequestRepository requestRepository;
    private final AccessService access;
    private final LoginConnectionRepository loginConnectionRepository;
    private final PlayerLikeRepository playerLikeRepository;
    private final GameEntryRepository gameEntryRepository;
    private final SosPostRepository sosPostRepository;
    private final MatchService matchService;
    private final UserReportRepository reportRepository;
    private final SosReplyRepository sosReplyRepository;
    private final SosReportRepository sosReportRepository;
    private final GroupChatService groupChatService;

    public AdminController(UserRepository userRepository, SuspensionRequestRepository requestRepository, AccessService access, SosReportRepository sosReportRepository,
        LoginConnectionRepository loginConnectionRepository, PlayerLikeRepository playerLikeRepository, GameEntryRepository gameEntryRepository,
        MatchService matchService, SosPostRepository sosPostRepository, SosReplyRepository sosReplyRepository, UserReportRepository reportRepository,
        GroupChatService groupChatService) {
        this.userRepository = userRepository;
        this.requestRepository = requestRepository;
        this.access = access;
        this.loginConnectionRepository = loginConnectionRepository;
        this.playerLikeRepository = playerLikeRepository;
        this.gameEntryRepository = gameEntryRepository;
        this.sosPostRepository = sosPostRepository;
        this.matchService = matchService;
        this.reportRepository = reportRepository;
        this.sosReplyRepository = sosReplyRepository;
        this.sosReportRepository = sosReportRepository;
        this.groupChatService = groupChatService;
    }

    // suspends user
    @PostMapping("/users/{id}/suspend")
    public String suspend(@PathVariable Long id, Authentication auth) {
        User actor = access.requireRole(auth, UserRole.ADMIN);
        User target = findUser(id);
        access.assertCanModerate(actor, target);

        target.setStatus(UserStatus.SUSPENDED);
        userRepository.save(target);
        closePendingRequestsFor(target.getId());

        return "redirect:/dashboard/admin";
    }

    // unsuspends
    @PostMapping("/users/{id}/unsuspend")
    public String unsuspend(@PathVariable Long id, Authentication auth) {
        access.requireRole(auth, UserRole.ADMIN);
        User target = findUser(id);
        target.setStatus(UserStatus.ACTIVE);
        target.setTimeoutUntil(null);
        userRepository.save(target);

        return "redirect:/dashboard/admin";
    }

    // approves request
    @PostMapping("/requests/{id}/approve")
    public String approve(@PathVariable Long id, Authentication auth) {
        access.requireRole(auth, UserRole.ADMIN);
        SuspensionRequest request = findRequest(id);
        if (request.getStatus() != RequestStatus.PENDING) {
            return "redirect:/dashboard/admin";
        }

        User target = findUser(request.getTargetedUserId());
        target.setStatus(UserStatus.SUSPENDED);
        request.setStatus(RequestStatus.APPROVED);
        userRepository.save(target);
        requestRepository.save(request);
        closePendingRequestsFor(target.getId());

        return "redirect:/dashboard/admin";
    }

    // denies request
    @PostMapping("/requests/{id}/deny")
    public String deny(@PathVariable Long id, Authentication auth) {
        access.requireRole(auth, UserRole.ADMIN);
        SuspensionRequest request = findRequest(id);
        if (request.getStatus() != RequestStatus.PENDING) {
            return "redirect:/dashboard/admin";
        }

        request.setStatus(RequestStatus.DENIED);
        requestRepository.save(request);

        return "redirect:/dashboard/admin";
    }

    @PostMapping("/users/{id}/delete")
    @Transactional
    public String delete(@PathVariable Long id, Authentication auth) {
        User actor = access.requireRole(auth, UserRole.ADMIN);
        User target = findUser(id);
        // can't delete yourself
        access.assertCanModerate(actor, target);

        if (target.getRole() == UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        reportRepository.deleteByReportedUser_Id(id);
        reportRepository.deleteByUser_Id(id);
        loginConnectionRepository.deleteByUserID(id);
        requestRepository.deleteByTargetUserId(id);
        playerLikeRepository.deleteBySenderId(id);
        playerLikeRepository.deleteByTargetId(id);
        // their matches and chat messages (Epic D)
        matchService.deleteAllForUser(id);
        // their group chats (US 49)
        groupChatService.deleteAllForUser(id);
        gameEntryRepository.deleteByUserId(id);

        // US 53: a post whose helpful answer is being deleted goes back to Open
        for (SosReply reply : sosReplyRepository.findByAuthorIdAndHelpfulTrue(id)) {
            reply.getPost().setStatus(SosStatus.OPEN);
        }
        sosReportRepository.deleteByReporterId(id);
        sosReportRepository.deleteByPostAuthorId(id);
        sosReportRepository.deleteByReplyAuthorId(id);
        // their replies, and other players' replies on their posts, must go before the posts 
        sosReplyRepository.deleteByAuthorId(id);
        sosReplyRepository.deleteByPostAuthorId(id);
        sosPostRepository.deleteByAuthorId(id);
        
        userRepository.delete(target);
        return "redirect:/dashboard/admin";
    }

    // helper functions

    // finds the user
    private User findUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // finds the request
    private SuspensionRequest findRequest(Long id) {
        return requestRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // lists out remaining requests and approves them
    private void closePendingRequestsFor(Long userId) {
        List<SuspensionRequest> pending = requestRepository.findByTargetUserIdAndStatus(userId, RequestStatus.PENDING);
        for (SuspensionRequest r : pending) {
            r.setStatus(RequestStatus.APPROVED);
        }
        requestRepository.saveAll(pending);
    }

}