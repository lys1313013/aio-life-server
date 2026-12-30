package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AchievementTallyTest {
    private static final LocalDate DAY = LocalDate.of(2024, 2, 29);

    @Test
    void testObserve_最大值与最早达成日独立_不虚构缺失的日期() {
        var tally = new AchievementTally();
        tally.observe(null, 100, "21", "22");
        tally.observe(DAY.plusDays(3), 40, "21", "22");
        tally.observe(DAY, 30, "21", "22");
        tally.observe(DAY.minusDays(1), 29, "21", "22");
        assertEquals(new AchievementProgress(100, DAY), tally.result().get("21"));
        assertEquals(new AchievementProgress(100, null), tally.result().get("22"));
    }

    @Test
    void testCumulative_同日多条保留_连续日去重并跨闰日() {
        var tally = new AchievementTally();
        var days = Stream.concat(
                        DAY.minusDays(4).datesUntil(DAY.plusDays(3)),
                        Stream.of(DAY, DAY.minusDays(6), DAY.minusDays(6)))
                .toList();
        tally.cumulative(days, "02");
        tally.streak(days, "24", "25");
        assertEquals(
                new AchievementProgress(10, DAY.plusDays(2)), tally.result().get("02"));
        assertEquals(new AchievementProgress(7, DAY.plusDays(2)), tally.result().get("24"));
        assertEquals(new AchievementProgress(7, null), tally.result().get("25"));
        tally.cumulative(Arrays.asList(DAY, null), "01");
        assertEquals(new AchievementProgress(1, DAY), tally.result().get("01"));
    }
}
