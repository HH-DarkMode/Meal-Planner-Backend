package darkmode.demo.activity;

import darkmode.demo.auth.User;
import darkmode.demo.auth.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AppUsageServiceTest {

    private AppUsageDayRepository appUsageDayRepository;
    private UserRepository userRepository;
    private AppUsageService service;

    @BeforeEach
    void setUp() {
        appUsageDayRepository = mock(AppUsageDayRepository.class);
        userRepository = mock(UserRepository.class);
        service = new AppUsageService(appUsageDayRepository, userRepository);
    }

    @Test
    void recordsOneUsageDayAndReturnsCurrentAndLongestStreaks() {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 42L);
        user.setUsername("user-a");
        when(userRepository.findByUsernameForUpdate("user-a")).thenReturn(Optional.of(user));
        when(appUsageDayRepository.existsByUserIdAndActivityDate(42L, LocalDate.now())).thenReturn(false);
        when(appUsageDayRepository.findByUserIdOrderByActivityDate(42L)).thenReturn(List.of(
                usageDay(LocalDate.now().minusDays(6)),
                usageDay(LocalDate.now().minusDays(5)),
                usageDay(LocalDate.now().minusDays(4)),
                usageDay(LocalDate.now().minusDays(1)),
                usageDay(LocalDate.now())));

        AppUsageStreakDto result = service.recordToday(authentication("user-a"));

        assertThat(result.current()).isEqualTo(2);
        assertThat(result.longest()).isEqualTo(3);
        verify(appUsageDayRepository).save(org.mockito.ArgumentMatchers.argThat(
                day -> day.getActivityDate().equals(LocalDate.now())));
    }

    @Test
    void doesNotSaveDuplicateUseForTheSameDay() {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 42L);
        user.setUsername("user-a");
        when(userRepository.findByUsernameForUpdate("user-a")).thenReturn(Optional.of(user));
        when(appUsageDayRepository.existsByUserIdAndActivityDate(42L, LocalDate.now())).thenReturn(true);
        when(appUsageDayRepository.findByUserIdOrderByActivityDate(42L)).thenReturn(
                List.of(usageDay(LocalDate.now())));

        service.recordToday(authentication("user-a"));

        org.mockito.Mockito.verify(appUsageDayRepository, org.mockito.Mockito.never())
                .save(org.mockito.ArgumentMatchers.any());
    }

    private AppUsageDay usageDay(LocalDate date) {
        return new AppUsageDay(null, date);
    }

    private UsernamePasswordAuthenticationToken authentication(String username) {
        return new UsernamePasswordAuthenticationToken(username, null);
    }
}
