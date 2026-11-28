package darkmode.demo.activity;

import darkmode.demo.auth.User;
import darkmode.demo.auth.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class AppUsageService {

    private final AppUsageDayRepository appUsageDayRepository;
    private final UserRepository userRepository;

    public AppUsageService(AppUsageDayRepository appUsageDayRepository, UserRepository userRepository) {
        this.appUsageDayRepository = appUsageDayRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public AppUsageStreakDto recordToday(Authentication authentication) {
        User user = userRepository.findByUsernameForUpdate(authentication.getName())
                .orElseThrow(() -> new IllegalStateException("Authenticated user no longer exists"));
        LocalDate today = LocalDate.now();
        if (!appUsageDayRepository.existsByUserIdAndActivityDate(user.getId(), today)) {
            appUsageDayRepository.save(new AppUsageDay(user.getId(), today));
        }
        return calculate(appUsageDayRepository.findByUserIdOrderByActivityDate(user.getId()), today);
    }

    private static AppUsageStreakDto calculate(List<AppUsageDay> usageDays, LocalDate today) {
        Set<LocalDate> dates = new HashSet<>();
        for (AppUsageDay usageDay : usageDays) {
            dates.add(usageDay.getActivityDate());
        }

        int longest = 0;
        int running = 0;
        LocalDate previous = null;
        for (LocalDate date : dates.stream().sorted().toList()) {
            running = previous == null || date.equals(previous.plusDays(1)) ? running + 1 : 1;
            longest = Math.max(longest, running);
            previous = date;
        }

        int current = 0;
        LocalDate cursor = dates.contains(today) ? today : today.minusDays(1);
        while (dates.contains(cursor)) {
            current++;
            cursor = cursor.minusDays(1);
        }
        return new AppUsageStreakDto(current, longest);
    }
}
