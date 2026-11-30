package com.group17.game.Controllers;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.group17.game.Models.CurrentUser;
import com.group17.game.Models.SosReportRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserReport;
import com.group17.game.Models.UserReportRepository;
import com.group17.game.Models.UserRepository;
import com.group17.game.Models.UserRole;
import com.group17.game.Utilities.SosPolicy;

@Controller
@RequestMapping("/report")
public class ReportController {
    private final UserRepository userRepository;
    private final UserReportRepository reportRepository;
    private final SosReportRepository sosReportRepository;

    public ReportController(UserRepository userRepository, UserReportRepository reportRepository, SosReportRepository sosReportRepository) {
        this.userRepository = userRepository;
        this.reportRepository = reportRepository;
        this.sosReportRepository = sosReportRepository;
    }

    boolean isValidReason(String reason) {
        return reason.equals("harassment") ||
                reason.equals("cheating") ||
                reason.equals("offensive") ||
                reason.equals("other");
    }

    @PostMapping("/user")
    public String viewTagsPage(
            Model model,
            @RequestParam Long reportedUserID,
            @RequestParam String description,
            @RequestParam String reason,
            @CurrentUser User user) {
        if (user.getId() == reportedUserID) {
            return "redirect:/dashboard?error=You can't report yourself";
        }

        if (reportRepository.findByUser_IdAndReportedUser_Id(user.getId(), reportedUserID).isPresent()) {
            return "redirect:/dashboard?error=You already reported this user";
        }

        String trimmed = description.strip();
        if (trimmed.length() < 5 || trimmed.length() > 255) {
            return "redirect:/dashboard?error=Report description must be 5-255 characters";
        }

        if (!isValidReason(reason)) {
            return "redirect:/dashboard?error=Invalid report reason";
        }

        Optional<User> reportedUser = userRepository.findById(reportedUserID);
        if (reportedUser.isEmpty()) {
            return "redirect:/dashboard?error=Must report an actual user";
        }

        UserReport newReport = new UserReport(
                user,
                reportedUser.get(),
                reason,
                description);

        reportRepository.save(newReport);

        return "redirect:/dashboard?message=Report submitted";
    }

    @GetMapping("/review")
    public String moderatorReportView(Authentication authentication,
            Model model,
            @CurrentUser User user) {
        if (user.getRole() != UserRole.MODERATOR && user.getRole() != UserRole.ADMIN) {
            return "redirect:/dashboard";
        }

        List<UserReport> unresolvedReports = reportRepository.findUnresolvedWithUsers();
        model.addAttribute("user", user);
        model.addAttribute("reports", unresolvedReports);
        model.addAttribute("sosReports", sosReportRepository.findByResolvedAtIsNullOrderByCreatedAtDesc());
        model.addAttribute("sosReportReasons", SosPolicy.REPORT_REASONS);

        return "reports";
    }

    @PostMapping("/resolve/{report}")
    public String resolveReport(
            Authentication authentication,
            Model model,
            @CurrentUser User user,
            @PathVariable("report") Long reportID) {
        if (user.getRole() != UserRole.MODERATOR && user.getRole() != UserRole.ADMIN) {
            return "redirect:/dashboard";
        }

        Optional<UserReport> reportOption = reportRepository.findById(reportID);
        if (reportOption.isEmpty()) {
            return "redirect:/report/review?error=Invalid report";
        }

        UserReport report = reportOption.get();
        if (report.isResolved()) {
            return "redirect:/report/review?error=Report already resolved";
        }

        report.setResolvedAt(Instant.now());
        report.setResolvedBy(user.getId());

        reportRepository.save(report);

        return "redirect:/report/review";
    }
}
