package com.group17.game.Controllers;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.group17.game.Models.CurrentUser;
import com.group17.game.Models.ProfileTag;
import com.group17.game.Models.ProfileTagRepository;
import com.group17.game.Models.ProfileTagType;
import com.group17.game.Models.Region;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@Controller
@RequestMapping("/player-setup")
public class PlayerSetupController {
    public record Settings(@NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate birthDate,
            Boolean hideAge, Region region, String mic, Set<String> schedule) {
        public Settings {
            schedule = schedule == null ? Set.of() : schedule;
        }
    }

    private final UserRepository users;
    private final ProfileTagRepository tags;

    public PlayerSetupController(UserRepository users, ProfileTagRepository tags) {
        this.users = users;
        this.tags = tags;
    }

    @ModelAttribute("regions")
    public Region[] regions() {
        return Region.values();
    }

    @ModelAttribute("earliestBirthDate")
    public LocalDate earliestBirthDate() {
        return LocalDate.now().minusYears(User.MAXIMUM_AGE + 1L).plusDays(1);
    }

    @ModelAttribute("latestBirthDate")
    public LocalDate latestBirthDate() {
        return LocalDate.now().minusYears(User.MINIMUM_AGE);
    }

    @GetMapping
    public String show(@CurrentUser User user, @RequestParam(defaultValue = "false") boolean edit, Model model) {
        List<ProfileTag> current = tags.findAllByUserId(user.getId());
        String mic = "";
        Set<String> schedule = new HashSet<>();
        for (ProfileTag tag : current) {
            if (tag.getType() == ProfileTagType.MIC) mic = tag.getTag();
            if (tag.getType() == ProfileTagType.SCHEDULE) schedule.add(tag.getTag());
        }
        boolean hideAge = user.getAge() != null && !user.isAgePublic();
        model.addAttribute("settings", new Settings(user.getBirthDate(), hideAge,
                user.getRegion(), mic, schedule));
        model.addAttribute("edit", edit);
        return "playerSetup";
    }

    @PostMapping
    @Transactional
    public String save(@Valid @ModelAttribute("settings") Settings settings, BindingResult errors,
            @RequestParam(defaultValue = "false") boolean edit, @CurrentUser User current, Model model) {
        if (errors.hasErrors()) {
            model.addAttribute("edit", edit);
            return "playerSetup";
        }
        LocalDate date = settings.birthDate();
        if (date != null && (date.isBefore(earliestBirthDate()) || date.isAfter(latestBirthDate()))) {
            errors.rejectValue("birthDate", "invalid");
        }
        Set<String> selected = new HashSet<>(settings.schedule());
        if (!ProfileTag.ALLOWED_TAGS.get(ProfileTagType.SCHEDULE).containsAll(selected)) {
            errors.rejectValue("schedule", "invalid", "Choose a listed play time.");
        }
        if (settings.mic() != null && !settings.mic().isBlank()) {
            if (ProfileTag.isValidTag(settings.mic(), ProfileTagType.MIC)) {
                selected.add(settings.mic());
            } else {
                errors.rejectValue("mic", "invalid", "Choose a listed microphone option.");
            }
        }
        if (errors.hasErrors()) {
            model.addAttribute("edit", edit);
            return "playerSetup";
        }

        User user = users.findForLike(current.getId()).orElseThrow();
        user.updateBirthDate(date, Boolean.FALSE.equals(settings.hideAge()));
        user.setRegion(settings.region());
        for (ProfileTag tag : tags.findAllByUserId(user.getId())) {
            if (tag.getType() == ProfileTagType.MIC || tag.getType() == ProfileTagType.SCHEDULE) {
                if (!selected.remove(tag.getTag())) tags.delete(tag);
            }
        }
        for (String value : selected) {
            ProfileTagType type = value.equals(settings.mic()) ? ProfileTagType.MIC : ProfileTagType.SCHEDULE;
            tags.save(new ProfileTag(user.getId(), value, type));
        }
        user.completePlayerSetup();
        return edit ? "redirect:/profile/me" : "redirect:/dashboard";
    }
}
