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

import com.group17.game.Models.SosPost;
import com.group17.game.Models.SosReply;
import com.group17.game.Models.SosReport;
import com.group17.game.Models.SosReportRepository;
import com.group17.game.Models.SosStatus;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRole;
import com.group17.game.Utilities.AccessService;

// US 55
@Controller
@RequestMapping("/report/sos")
public class SosModerationController {
    private static final String QUEUE = "redirect:/report/review";

    private final SosReportRepository sosReportRepository;
    private final AccessService access;

    public SosModerationController(SosReportRepository sosReportRepository, AccessService access) {
        this.sosReportRepository = sosReportRepository;
        this.access = access;
    }

    // Hides the reported post or reply for everyone and closes every open report about it
    @PostMapping("/{reportId}/remove")
    @Transactional
    public String remove(@PathVariable Long reportId, Authentication auth) {
        User moderator = access.requireRole(auth, UserRole.MODERATOR, UserRole.ADMIN);
        SosReport report = findOpenReport(reportId);

        if (report.isAboutReply()) {
            SosReply reply = report.getReply();
            reply.setRemoved(true);
            // a removed answer can't be the helpful one, so the asker can pick another
            if (reply.isHelpful()) {
                reply.setHelpful(false);
                reply.getPost().setStatus(SosStatus.OPEN);
            }
        } else {
            report.getPost().setRemoved(true);
        }

        resolveAllAbout(report, moderator, SosReport.REMOVED);
        return QUEUE;
    }

    // Keeps the post or reply and closes every open report about it
    @PostMapping("/{reportId}/dismiss")
    @Transactional
    public String dismiss(@PathVariable Long reportId, Authentication auth) {
        User moderator = access.requireRole(auth, UserRole.MODERATOR, UserRole.ADMIN);
        SosReport report = findOpenReport(reportId);

        resolveAllAbout(report, moderator, SosReport.DISMISSED);
        return QUEUE;
    }

    // helper functions

    private SosReport findOpenReport(Long reportId) {
        SosReport report = sosReportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (report.isResolved()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return report;
    }

    // Several players may have reported the same thing; one decision handles all their reports
    private void resolveAllAbout(SosReport report, User moderator, String outcome) {
        SosPost post = report.getPost();
        List<SosReport> open = report.isAboutReply()
                ? sosReportRepository.findByReplyIdAndResolvedAtIsNull(report.getReply().getId())
                : sosReportRepository.findByPostIdAndReplyIsNullAndResolvedAtIsNull(post.getId());
        for (SosReport each : open) {
            each.resolve(moderator.getId(), outcome);
        }
        sosReportRepository.saveAll(open);
    }
}