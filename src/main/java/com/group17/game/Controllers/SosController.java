package com.group17.game.Controllers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.group17.game.Models.CurrentUser;
import com.group17.game.Models.GameEntry;
import com.group17.game.Models.GameEntryRepository;
import com.group17.game.Models.SosPost;
import com.group17.game.Models.SosPostRepository;
import com.group17.game.Models.SosReply;
import com.group17.game.Models.SosReplyRepository;
import com.group17.game.Models.SosReport;
import com.group17.game.Models.SosReportRepository;
import com.group17.game.Models.SosStatus;
import com.group17.game.Models.SosType;
import com.group17.game.Models.User;
import com.group17.game.Utilities.AvailableGameCatalog;
import com.group17.game.Utilities.SosPolicy;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// SOS Hub: players post short requests for help with a game (US 51)
@Controller
@RequestMapping("/sos")
public class SosController {

    private final SosPostRepository sosPostRepository;
    private final AvailableGameCatalog availableGameCatalog;
    private final GameEntryRepository gameEntryRepository;
    private final SosReplyRepository sosReplyRepository;
    private final SosReportRepository sosReportRepository;

    public SosController(
            SosPostRepository sosPostRepository,
            AvailableGameCatalog availableGameCatalog,
            GameEntryRepository gameEntryRepository,
            SosReplyRepository sosReplyRepository,
            SosReportRepository sosReportRepository) {
        this.sosPostRepository = sosPostRepository;
        this.availableGameCatalog = availableGameCatalog;
        this.gameEntryRepository = gameEntryRepository;
        this.sosReplyRepository = sosReplyRepository;
        this.sosReportRepository = sosReportRepository;
    }

    // Shows every SOS, newest first, with optional filters
    @GetMapping("")
    public String showHub(Model model, @CurrentUser User user,
                          @RequestParam(required = false) String game,
                          @RequestParam(required = false) String type,
                          @RequestParam(required = false) String tag) {

        String gameFilter = availableGameCatalog.findGame(game).orElse(null);
        SosType typeFilter = SosPolicy.parseType(type).orElse(null);
        // "#Boss-Fight" -> "boss-fight"
        String tagFilter = SosPolicy.parseHashtags(tag).stream().findFirst().orElse(null);

        Set<String> myGames = myGameNames(user);

        List<SosPost> posts = new ArrayList<>(sosPostRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .filter(post -> !post.isRemoved())
                .filter(post -> gameFilter == null || post.getGameName().equalsIgnoreCase(gameFilter))
                .filter(post -> typeFilter == null || post.getType() == typeFilter)
                .filter(post -> tagFilter == null || post.getHashtags().contains(tagFilter))
                .toList());
        // Games on the player's list first
        posts.sort(Comparator.comparing((SosPost post) -> !myGames.contains(lower(post.getGameName()))));

        model.addAttribute("user", user);
        model.addAttribute("posts", posts);
        model.addAttribute("myGames", myGames);
        model.addAttribute("games", List.copyOf(availableGameCatalog.all().keySet()));
        model.addAttribute("types", SosType.values());
        model.addAttribute("suggestedHashtags", SosPolicy.SUGGESTED_HASHTAGS);
        model.addAttribute("selectedGame", gameFilter);
        model.addAttribute("selectedType", typeFilter);
        model.addAttribute("selectedTag", tagFilter);
        model.addAttribute("filtering", gameFilter != null || typeFilter != null || tagFilter != null);
        return "sosHub";
    }

    // Shows the New SOS form. After a failed post, the flash attributes refill it.
    @GetMapping("/new")
    public String showNewForm(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("games", List.copyOf(availableGameCatalog.all().keySet()));
        model.addAttribute("types", SosType.values());
        model.addAttribute("suggestedHashtags", SosPolicy.SUGGESTED_HASHTAGS);
        return "sosNew";
    }

    // Saves a new SOS as Open.
    @PostMapping("")
    public String createPost(
            @CurrentUser User user,
            @RequestParam(required = false) String gameName,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String details,
            @RequestParam(required = false) String hashtags,
            RedirectAttributes redirect) {

        if (user == null) {
            return "redirect:/auth/login";
        }

        String cleanTitle = title == null ? "" : title.strip();
        // Browsers send a line break as \r\n but count it as one character
        String cleanDetails = details == null ? "" : details.replace("\r\n", "\n").strip();
        List<String> tags = SosPolicy.parseHashtags(hashtags);
        Optional<String> game = availableGameCatalog.findGame(gameName);
        SosType sosType = SosPolicy.parseType(type).orElse(null);

        Optional<String> problem;
        if (gameName == null || gameName.isBlank()) {
            problem = Optional.of("Please choose a game.");
        } else if (game.isEmpty()) {
            problem = Optional.of("Please choose a game from the catalogue.");
        } else {
            problem = SosPolicy.validate(sosType, cleanTitle, cleanDetails, tags);
        }

        if (problem.isPresent()) {
            redirect.addFlashAttribute("error", problem.get());
            // keep what the player typed so they don't lose it
            redirect.addFlashAttribute("gameName", gameName);
            redirect.addFlashAttribute("type", sosType);
            redirect.addFlashAttribute("title", title);
            redirect.addFlashAttribute("details", details);
            redirect.addFlashAttribute("hashtags", hashtags);
            return "redirect:/sos/new";
        }

        SosPost post = sosPostRepository.save(
                new SosPost(user, game.get(), sosType, cleanTitle, cleanDetails, tags));

        redirect.addFlashAttribute("success", "Your SOS has been posted.");
        return "redirect:/sos/" + post.getId();
    }

    // Shows one SOS and its replies
    @GetMapping("/{id}")
    public String showPost(
            @PathVariable Long id,
            Model model,
            @CurrentUser User user,
            RedirectAttributes redirect) {

        SosPost post = sosPostRepository.findById(id).orElse(null);

        if (post == null) {
            redirect.addFlashAttribute("error", "That SOS could not be found.");
            return "redirect:/sos";
        }

        if (post.isRemoved()) {
            redirect.addFlashAttribute("error", "That SOS was removed by a moderator.");
            return "redirect:/sos";
        }

        model.addAttribute("user", user);
        model.addAttribute("post", post);
        boolean isAuthor = user != null && Objects.equals(post.getAuthor().getId(), user.getId());
        model.addAttribute("replies", sosReplyRepository.findByPostIdAndRemovedFalseOrderByHelpfulDescCreatedAtAscIdAsc(post.getId()));
        model.addAttribute("canMarkHelpful", isAuthor && post.getStatus() != SosStatus.SOLVED);
        model.addAttribute("reportReasons", SosPolicy.REPORT_REASONS);
        return "sosPost";
    }

    @PostMapping("/{id}/replies")
    public String createReply(
            @PathVariable Long id,
            @RequestParam(required = false) String text,
            @CurrentUser User user,
            RedirectAttributes redirect) {

        if (user == null) {
            return "redirect:/auth/login";
        }

        SosPost post = sosPostRepository.findById(id).orElse(null);
        if (post == null || post.isRemoved()) {
            return postNotFound(redirect);
        }

        // Browsers send a line break as \r\n but count it as one character
        String cleanText = text == null ? "" : text.replace("\r\n", "\n").strip();

        Optional<String> problem = SosPolicy.validateReply(cleanText);
        if (problem.isPresent()) {
            redirect.addFlashAttribute("error", problem.get());
            redirect.addFlashAttribute("replyText", text);
            return "redirect:/sos/" + post.getId();
        }

        sosReplyRepository.save(new SosReply(post, user, cleanText));

        redirect.addFlashAttribute("success", "Your reply has been posted.");
        return "redirect:/sos/" + post.getId();
    }

    // The author marks one reply as helpful, which solves the post. This can't be changed afterwards.
    @PostMapping("/{id}/replies/{replyId}/helpful")
    @Transactional
    public String markHelpful(
            @PathVariable Long id,
            @PathVariable Long replyId,
            @CurrentUser User user,
            RedirectAttributes redirect) {

        if (user == null) {
            return "redirect:/auth/login";
        }

        SosPost post = sosPostRepository.findWithLockById(id).orElse(null);
        if (post == null || post.isRemoved()) {
            return postNotFound(redirect);
        }

        // Only the player who asked can choose the helpful answer
        if (!Objects.equals(post.getAuthor().getId(), user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        String backToPost = "redirect:/sos/" + post.getId();
        SosReply reply = sosReplyRepository.findById(replyId).orElse(null);

        if (reply == null || reply.isRemoved() || !Objects.equals(reply.getPost().getId(), post.getId())) {
            redirect.addFlashAttribute("error", "That reply could not be found.");
            return backToPost;
        }
        if (post.getStatus() == SosStatus.SOLVED) {
            redirect.addFlashAttribute("error", "This SOS is already solved.");
            return backToPost;
        }
        // Otherwise players could raise their own helpful count
        if (Objects.equals(reply.getAuthor().getId(), user.getId())) {
            redirect.addFlashAttribute("error", "You can't mark your own reply as helpful.");
            return backToPost;
        }

        reply.setHelpful(true);
        post.setStatus(SosStatus.SOLVED);
        sosReplyRepository.save(reply);
        sosPostRepository.save(post);

        redirect.addFlashAttribute("success", "Marked as helpful. Your SOS is now solved.");
        return backToPost;
    }

    @PostMapping("/{id}/report")
    public String reportPost(
            @PathVariable Long id,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false) String description,
            @CurrentUser User user,
            RedirectAttributes redirect) {

        if (user == null) {
            return "redirect:/auth/login";
        }

        SosPost post = sosPostRepository.findById(id).orElse(null);
        if (post == null || post.isRemoved()) {
            return postNotFound(redirect);
        }

        String backToPost = "redirect:/sos/" + post.getId();
        if (Objects.equals(post.getAuthor().getId(), user.getId())) {
            redirect.addFlashAttribute("error", "You can't report your own SOS.");
            return backToPost;
        }
        if (sosReportRepository.existsByReporterIdAndPostIdAndReplyIsNull(user.getId(), post.getId())) {
            redirect.addFlashAttribute("error", "You already reported this SOS.");
            return backToPost;
        }

        return saveReport(user, post, null, reason, description, redirect);
    }

    // Any player can also report a reply
    @PostMapping("/{id}/replies/{replyId}/report")
    public String reportReply(
            @PathVariable Long id,
            @PathVariable Long replyId,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false) String description,
            @CurrentUser User user,
            RedirectAttributes redirect) {

        if (user == null) {
            return "redirect:/auth/login";
        }

        SosPost post = sosPostRepository.findById(id).orElse(null);
        if (post == null || post.isRemoved()) {
            return postNotFound(redirect);
        }

        String backToPost = "redirect:/sos/" + post.getId();
        SosReply reply = sosReplyRepository.findById(replyId).orElse(null);
        if (reply == null || reply.isRemoved() || !Objects.equals(reply.getPost().getId(), post.getId())) {
            redirect.addFlashAttribute("error", "That reply could not be found.");
            return backToPost;
        }
        if (Objects.equals(reply.getAuthor().getId(), user.getId())) {
            redirect.addFlashAttribute("error", "You can't report your own reply.");
            return backToPost;
        }
        if (sosReportRepository.existsByReporterIdAndReplyId(user.getId(), reply.getId())) {
            redirect.addFlashAttribute("error", "You already reported this reply.");
            return backToPost;
        }

        return saveReport(user, post, reply, reason, description, redirect);
    }

    // reply is null when the post itself is reported
    private String saveReport(User user, SosPost post, SosReply reply, String reason, String description,
            RedirectAttributes redirect) {
        String cleanDescription = description == null ? "" : description.replace("\r\n", "\n").strip();

        Optional<String> problem = SosPolicy.validateReport(reason, cleanDescription);
        if (problem.isPresent()) {
            redirect.addFlashAttribute("error", problem.get());
            return "redirect:/sos/" + post.getId();
        }

        sosReportRepository.save(new SosReport(user, post, reply, reason, cleanDescription));

        redirect.addFlashAttribute("success", "Thanks. A moderator will review your report.");
        return "redirect:/sos/" + post.getId();
    }

    // helper functions
    private Set<String> myGameNames(User user) {
        if (user == null) return Set.of();
        return gameEntryRepository.findByUserIdOrderByGameNameAsc(user.getId()).stream()
                .map(GameEntry::getGameName)
                .map(SosController::lower)
                .collect(Collectors.toSet());
    }

    private static String lower(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    private String postNotFound(RedirectAttributes redirect) {
        redirect.addFlashAttribute("error", "That SOS could not be found.");
        return "redirect:/sos";
    }
}