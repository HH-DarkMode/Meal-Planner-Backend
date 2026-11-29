package darkmode.demo.activity;

import darkmode.demo.auth.User;
import darkmode.demo.auth.UserRepository;
import darkmode.demo.dto.StreakSummaryDto;
import darkmode.demo.streak.StreakCalculator;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class AppUsageService {

    private final AppUsageDayRepository appUsageDayRepository;
    private final UserRepository userRepository;

    public AppUsageService(AppUsageDayRepository appUsageDayRepository, UserRepository userRepository) {
        this.appUsageDayRepository = appUsageDayRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public StreakSummaryDto recordToday(Authentication authentication, LocalDate today) {
        User user = userRepository.findByUsernameForUpdate(authentication.getName())
                .orElseThrow(() -> new IllegalStateException("Authenticated user no longer exists"));
        LocalDate activityDate = today != null ? today : LocalDate.now();
        if (!appUsageDayRepository.existsByUserIdAndActivityDate(user.getId(), activityDate)) {
            appUsageDayRepository.save(new AppUsageDay(user.getId(), activityDate));
        }
        return StreakCalculator.calculate(
                appUsageDayRepository.findByUserIdOrderByActivityDate(user.getId()).stream()
                        .map(AppUsageDay::getActivityDate)
                        .toList(),
                activityDate);
    }
}
