package darkmode.demo.activity;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/activity")
public class AppUsageController {

    private final AppUsageService appUsageService;

    public AppUsageController(AppUsageService appUsageService) {
        this.appUsageService = appUsageService;
    }

    @PostMapping("/use")
    public AppUsageStreakDto recordUsage(Authentication authentication) {
        return appUsageService.recordToday(authentication);
    }
}
