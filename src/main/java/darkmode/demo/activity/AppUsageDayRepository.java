package darkmode.demo.activity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface AppUsageDayRepository extends JpaRepository<AppUsageDay, Long> {

    boolean existsByUserIdAndActivityDate(Long userId, LocalDate activityDate);

    List<AppUsageDay> findByUserIdOrderByActivityDate(Long userId);
}
