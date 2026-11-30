package com.group17.game.Controllers;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import com.group17.game.DTOs.MatchViews.MatchSummary;
import com.group17.game.Models.ActivityStatus;
import com.group17.game.Models.ChatMessageRepository;
import com.group17.game.Models.CurrentUser;
import com.group17.game.Models.GameEntryRepository;
import com.group17.game.Models.ProfileTag;
import com.group17.game.Models.ProfileTagRepository;
import com.group17.game.Models.SosReplyRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;

import jakarta.servlet.http.HttpServletRequest;

// US 43
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.web.util.UriUtils;

import com.group17.game.Utilities.UsernamePolicy;

// US 44
import java.time.Duration;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.group17.game.Models.ProfilePicture;
import com.group17.game.Models.ProfilePictureRepository;
import com.group17.game.Utilities.AvatarImages;
import com.group17.game.Utilities.MatchService;
import com.group17.game.Utilities.AvatarImages.InvalidAvatarException;

// Like from a profile (Search Users / Search Games)
import com.group17.game.Models.AgeRange;
import com.group17.game.Models.PlayerLikeRepository;
import com.group17.game.Models.PlayerMatch;
import com.group17.game.Models.PlayerMatchRepository;


@Controller
@RequestMapping("/profile") // prefixes /profile to other routes in here
public class ProfileController {
    static final DateTimeFormatter USERNAME_DATE_FORMAT = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());
    static final DateTimeFormatter AVATAR_DATE_FORMAT = DateTimeFormatter
            .ofPattern("MMMM d, yyyy 'at' h:mm a", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    private final UserRepository userRepository;
    private final GameEntryRepository gameEntryRepository;
    private final ProfileTagRepository profileTagRepository;
    private final ProfilePictureRepository profilePictureRepository;
    private final PlayerLikeRepository playerLikeRepository;
    private final PlayerMatchRepository playerMatchRepository;
    private final SosReplyRepository sosReplyRepository;
    private final MatchService matchService;
    private final ChatMessageRepository messageRepository;

    public ProfileController(UserRepository userRepo, GameEntryRepository gameEntryRepo,
            ProfileTagRepository profileTagRepository, ProfilePictureRepository profilePictureRepository,
            PlayerLikeRepository playerLikeRepository, PlayerMatchRepository playerMatchRepository,
            SosReplyRepository sosReplyRepository, MatchService matchService, ChatMessageRepository messageRepository) {
        this.userRepository = userRepo;
        this.gameEntryRepository = gameEntryRepo;
        this.profileTagRepository = profileTagRepository;
        this.profilePictureRepository = profilePictureRepository;
        this.matchService = matchService;
        this.messageRepository = messageRepository;
        this.playerLikeRepository = playerLikeRepository;
        this.playerMatchRepository = playerMatchRepository;
        this.sosReplyRepository = sosReplyRepository;
    }

    @GetMapping("/me")
    public String getUserProfile(Model model, @CurrentUser User user) {
        return "redirect:/profile/" + user.getId();
    }

    @PostMapping("/me/status")
    public String updateUserActivity(
            @RequestParam String status,
            @CurrentUser User user,
            HttpServletRequest request) {

        if (user == null) {
            return "redirect:/auth/login";
        }

        ActivityStatus activityStatus;

        try {
            activityStatus = ActivityStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException e) {
            return "redirect:/dashboard?error=Failed to update status.";
        }

        user.setActivityStatus(activityStatus);

        // ONLINE resumes automatic status management
        user.setManualStatusOverride(
                activityStatus != ActivityStatus.ONLINE);

        userRepository.save(user);

        String referer = request.getHeader("Referer");

        if (referer == null || !referer.startsWith("/") || referer.startsWith("//")) {
            return "redirect:/dashboard";
        }

        return "redirect:" + referer;
    }

    @PostMapping("/me/username")
    public String changeUsername(@RequestParam String username, @CurrentUser User user) {
        String newUsername = username.trim();
        Instant now = Instant.now();

        if (!user.canChangeUsername(now)) {
            return usernameError(user, "You can't change your username yet.");
        }

        Optional<String> problem = UsernamePolicy.validate(newUsername);
        if (problem.isPresent()) {
            return usernameError(user, problem.get());
        }

        if (newUsername.equals(user.getUsername())) {
            return usernameError(user, "That's already your username.");
        }

        if (userRepository.existsByUsernameIgnoreCaseAndIdNot(newUsername, user.getId())) {
            return usernameError(user, "That username is already taken.");
        }

        user.setUsername(newUsername);
        user.setUsernameChangedAt(now);
        userRepository.save(user);

        return "redirect:/profile/" + user.getId() + "?usernameChanged";
    }

    private String usernameError(User user, String message) {
        return "redirect:/profile/" + user.getId() + "?usernameError="
                + UriUtils.encodeQueryParam(message, StandardCharsets.UTF_8);
    }

    private String formatNextUsernameChange(User user) {
        Instant next = user.getNextUsernameChangeAt();
        return next == null ? null : USERNAME_DATE_FORMAT.format(next);
    }

    @PostMapping("/me/avatar")
    @Transactional
    public String changeAvatar(@RequestParam(name = "avatar", required = false) MultipartFile file,
            @CurrentUser User user) {
        Instant now = Instant.now();

        if (!user.canChangeAvatar(now)) {
            return avatarError(user, "You can only change your profile picture once a day.");
        }

        if (file == null || file.isEmpty()) {
            return avatarError(user, AvatarImages.EMPTY);
        }

        byte[] image;
        try {
            image = AvatarImages.process(file.getBytes());
        } catch (InvalidAvatarException e) {
            return avatarError(user, e.getMessage());
        } catch (java.io.IOException e) {
            return avatarError(user, AvatarImages.UNREADABLE);
        }

        ProfilePicture picture = profilePictureRepository.findById(user.getId())
                .orElseGet(() -> new ProfilePicture(user.getId(), image, now));
        picture.setImage(image);
        picture.setUpdatedAt(now);
        profilePictureRepository.save(picture);

        // the ?v= part makes browsers fetch the new picture instead of a cached old one
        user.setAvatar("/profile/" + user.getId() + "/avatar?v=" + now.getEpochSecond());
        user.setAvatarChangedAt(now);
        userRepository.save(user);

        return "redirect:/profile/" + user.getId() + "?avatarChanged";
    }

    @GetMapping("/{userID}/avatar")
    public ResponseEntity<byte[]> getAvatar(@PathVariable("userID") long userID) {
        return profilePictureRepository.findById(userID)
                .map(picture -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_PNG)
                        // short, so a picture a moderator removed doesn't stay cached for long
                        .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                        .body(picture.getImage()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private String avatarError(User user, String message) {
        return "redirect:/profile/" + user.getId() + "?avatarError="
                + UriUtils.encodeQueryParam(message, StandardCharsets.UTF_8);
    }

    private String formatNextAvatarChange(User user) {
        Instant next = user.getNextAvatarChangeAt();
        return next == null ? null : AVATAR_DATE_FORMAT.format(next);
    }

    // Blocks the provided USER ID, not the current user
    @PostMapping("/{userID}/block")
    public String blockUser(
            @CurrentUser User user,
            @PathVariable("userID") Long blockedID) {
        Optional<User> blockedOption = userRepository.findById(blockedID);
        if (blockedOption.isEmpty()) {
            return "redirect:/dashboard?error=Must block an actual user";
        }

        User blockedUser = blockedOption.get();
        if (blockedUser.getId() == user.getId()) {
            return "redirect:/dashboard?error=Can't block yourself";
        }

        // remove matches/cha
        List<MatchSummary> matches = matchService.activeMatches(user.getId()).stream().filter(
                match -> match.otherId() == blockedUser.getId()).toList();
        for (MatchSummary summary : matches) {
            messageRepository.deleteByPlayerMatchId(summary.matchId());
            matchService.unmatch(summary.matchId(), blockedUser.getId());
        }

        user.blockUser(blockedUser.getId());
        userRepository.save(user);

        return "redirect:/dashboard?message=Blocked " + blockedUser.getUsername();
    }

    @PostMapping("/{userID}/unblock")
    public String unblockUser(
            @CurrentUser User user,
            @PathVariable("userID") Long blockedID) {
        Optional<User> blockedOption = userRepository.findById(blockedID);
        if (blockedOption.isEmpty()) {
            return "redirect:/dashboard?error=Must block an actual user";
        }

        User blockedUser = blockedOption.get();
        user.unblockUser(blockedID);
        userRepository.save(user);

        return "redirect:/profile/" + user.getId() + "?message=Unblocked " + blockedUser.getUsername();
    }

    @GetMapping("/search")
    public String searchProfile(
            Model model,
            @CurrentUser User viewer,
            @RequestParam(name = "error", required = false) String error,
            @RequestParam(name = "usernameFilter", required = false) String usernameFilter) {
        if (usernameFilter != null) {
            List<User> users = userRepository.findByUsernameContaining(usernameFilter).stream()
                    .filter(u -> !viewer.hasBlockedUser(u.getId()) && !u.hasBlockedUser(viewer.getId()))
                    .toList();
            for (User u : users) {
                u.setPasswordHash("");
                u.setEmail("");
            }

            model.addAttribute("results", users);
            if (users.size() <= 0) {
                model.addAttribute("error", "No matching users found");
            }
        }

        if (error != null) {
            model.addAttribute("error", error);
        }

        return "profileSearch";
    }

    @GetMapping("/{userID}")
    public String getUserProfile(@PathVariable("userID") long userID, Model model, @CurrentUser User user) {
        Optional<User> profileOption = userRepository.findById(userID);
        if (profileOption.isEmpty()) {
            return "redirect:/profile/search?error=User doesn't exist";
        }

        User profile = profileOption.get();
        if (profile.hasBlockedUser(user.getId()) || user.hasBlockedUser(profile.getId())) {
            return "redirect:/dashboard";
        }

        // before the email/password are blanked below, so these lookups never save the blanked copy
        addLikeState(model, user, profile);
        model.addAttribute("helpfulAnswers", sosReplyRepository.countByAuthorIdAndHelpfulTrueAndRemovedFalse(userID));
        profile.setPasswordHash("");
        profile.setEmail("");
        model.addAttribute("profile", profile);
        model.addAttribute("user", user);
        model.addAttribute("games", gameEntryRepository.findByUserIdOrderByGameNameAsc(userID));
        model.addAttribute("tags", profileTagRepository.findAllByUserId(userID));
        // Only the owner gets a link to edit their list
        boolean isOwner = user != null && user.getId() == userID;
        model.addAttribute("isOwner", isOwner);
        model.addAttribute("nextUsernameChange", isOwner ? formatNextUsernameChange(user) : null);
        model.addAttribute("canChangeUsername", isOwner && user.canChangeUsername(Instant.now()));
        model.addAttribute("nextAvatarChange", isOwner ? formatNextAvatarChange(user) : null);
        model.addAttribute("canChangeAvatar", isOwner && user.canChangeAvatar(Instant.now()));
        
        List<User> blocked = userRepository.findAllById(user.getBlockedUsers());
        model.addAttribute("blockedUsers", isOwner ? blocked : Collections.emptyList());


        return "profile";
    }

    // What the Like area on another player's profile shows:
    // "like" = Like button, "liked" = this player already liked them,
    // "matched" = they already matched (link to the chat), null = nothing
    private void addLikeState(Model model, User viewer, User profile) {
        String likeState = null;
        Long matchId = null;

        if (viewer != null && viewer.getId() != profile.getId() && sameAgeGroup(viewer, profile)) {
            long userAId = Math.min(viewer.getId(), profile.getId());
            long userBId = Math.max(viewer.getId(), profile.getId());
            Optional<PlayerMatch> match = playerMatchRepository.findByUserAIdAndUserBId(userAId, userBId);

            if (match.isPresent()) {
                // an ended match can't start again, so nothing is shown after an unmatch (US 50)
                if (match.get().isActive()) {
                    likeState = "matched";
                    matchId = match.get().getId();
                }
            } else if (playerLikeRepository.existsBySenderIdAndTargetId(viewer.getId(), profile.getId())) {
                likeState = "liked";
            } else {
                likeState = "like";
            }
        }

        model.addAttribute("likeState", likeState);
        model.addAttribute("matchId", matchId);
    }

    // Same rule as the dashboard: teens only match with teens, adults only with adults
    private static boolean sameAgeGroup(User viewer, User profile) {
        if (viewer.getAgeRange() == null || profile.getAgeRange() == null) {
            return false;
        }
        return (viewer.getAgeRange() == AgeRange.TEEN) == (profile.getAgeRange() == AgeRange.TEEN);
    }

    @GetMapping("/{userID}/tags")
    @ResponseBody
    public List<ProfileTag> addTagToUserProfile(@PathVariable("userID") long userID, Model model) {
        Optional<User> user = userRepository.findById(userID);
        if (user.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        List<ProfileTag> tags = profileTagRepository.findAllByUserId(userID);
        return tags;
    }
}
