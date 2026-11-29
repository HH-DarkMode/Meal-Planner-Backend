package darkmode.demo.activity;

import darkmode.demo.dto.StreakSummaryDto;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/activity")
public class AppUsageController {

    private final AppUsageService appUsageService;

    public AppUsageController(AppUsageService appUsageService) {
        this.appUsageService = appUsageService;
    }

    @PostMapping("/use")
    public StreakSummaryDto recordUsage(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate today,
            Authentication authentication) {
        return appUsageService.recordToday(authentication, today);
    }
}
