package darkmode.demo.streak;

import darkmode.demo.dto.StreakSummaryDto;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

public final class StreakCalculator {

    private StreakCalculator() {
    }

    public static StreakSummaryDto calculate(Collection<LocalDate> completedDates, LocalDate today) {
        Set<LocalDate> dates = new HashSet<>(completedDates);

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
        return new StreakSummaryDto(current, longest);
    }
}
