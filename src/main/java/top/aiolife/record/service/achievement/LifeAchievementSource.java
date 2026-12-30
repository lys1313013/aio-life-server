package top.aiolife.record.service.achievement;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.mapper.LifeAchievementMapper;
import top.aiolife.record.mapper.LifeAchievementMapper.CompletedGoal;
import top.aiolife.record.mapper.LifeAchievementMapper.DayCount;
import top.aiolife.record.mapper.LifeAchievementMapper.Event;

/** 36–57。Mapper 按日期升序返回，按业务日期回算首次达成时间。 */
@Component
@RequiredArgsConstructor
public class LifeAchievementSource implements AchievementSource {
    private final LifeAchievementMapper mapper;

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var tally = new AchievementTally();
        thoughts(tally, mapper.thoughtDays(userId, today));
        memos(tally, mapper.memoDays(userId, today));
        tasks(tally, mapper.taskDays(userId, today));
        goals(tally, mapper.completedGoals(userId, today));
        events(tally, mapper.events(userId, today));
        milestones(tally, mapper.milestoneDays(userId, today));
        return tally.result();
    }

    private static void thoughts(AchievementTally tally, List<DayCount> days) {
        tally.observe(null, 0, "36", "37", "38", "39");
        int total = 0;
        int monthDays = 0;
        LocalDate previous = null;
        for (DayCount row : days) {
            total = Math.addExact(total, row.total());
            tally.observe(row.day(), total, "36", "37", "38");
            LocalDate month = row.day().withDayOfMonth(1);
            monthDays = month.equals(previous) ? monthDays + 1 : 1;
            tally.observe(row.day(), monthDays, "39");
            previous = month;
        }
    }

    private static void memos(AchievementTally tally, List<DayCount> days) {
        tally.observe(null, 0, "40", "41", "42", "43");
        int total = 0;
        int weeks = 0;
        LocalDate previous = null;
        for (DayCount row : days) {
            total = Math.addExact(total, row.total());
            tally.observe(row.day(), total, "40", "41", "42");
            LocalDate monday = row.day().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            if (monday.equals(previous)) {
                continue;
            }
            weeks = monday.minusWeeks(1).equals(previous) ? weeks + 1 : 1;
            tally.observe(row.day(), weeks, "43");
            previous = monday;
        }
    }

    private static void tasks(AchievementTally tally, List<DayCount> days) {
        tally.observe(null, 0, "44", "45", "46", "47");
        int total = 0;
        int onTime = 0;
        for (DayCount row : days) {
            total = Math.addExact(total, row.total());
            onTime = Math.addExact(onTime, row.onTime());
            tally.observe(row.day(), total, "44", "45", "46");
            tally.observe(row.day(), onTime, "47");
        }
    }

    private static void goals(AchievementTally tally, List<CompletedGoal> rows) {
        tally.observe(null, 0, "48", "49", "50");
        int total = 0;
        for (CompletedGoal row : rows) {
            tally.observe(row.day(), ++total, "48", "49");
            if (row.allChildrenDone() != 1) {
                continue;
            }
            // 父子可能以任意顺序完成；有完成状态但日期缺失时，不虚构达成日。
            LocalDate day = null;
            if (row.day() != null && row.lastChildDay() != null) {
                day = row.day().isAfter(row.lastChildDay()) ? row.day() : row.lastChildDay();
            }
            tally.observe(day, 1, "50");
        }
    }

    private static void events(AchievementTally tally, List<Event> rows) {
        tally.observe(null, 0, "51", "52", "53", "54", "55");
        Set<String> cities = new HashSet<>();
        Set<String> types = new HashSet<>();
        int total = 0;
        int reviews = 0;
        for (Event row : rows) {
            tally.observe(row.day(), ++total, "51", "52");
            if (row.city() != null
                    && !row.city().isBlank()
                    && cities.add(row.city().strip())) {
                tally.observe(row.day(), cities.size(), "53");
            }
            if (row.eventType() != null
                    && !row.eventType().isBlank()
                    && types.add(row.eventType().strip())) {
                tally.observe(row.day(), types.size(), "54");
            }
            if (row.reviewed() == 1) {
                tally.observe(row.day(), ++reviews, "55");
            }
        }
    }

    private static void milestones(AchievementTally tally, List<LocalDate> days) {
        tally.observe(days.isEmpty() ? null : days.getFirst(), days.size(), "56");
        tally.observe(null, 0, "57");
        Set<Integer> years = new HashSet<>();
        for (LocalDate day : days) {
            if (years.add(day.getYear())) {
                tally.observe(day, years.size(), "57");
            }
        }
    }
}
