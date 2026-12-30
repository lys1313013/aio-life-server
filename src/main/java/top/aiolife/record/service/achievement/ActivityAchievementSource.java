package top.aiolife.record.service.achievement;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.mapper.IExerciseRecordMapper;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.mapper.LifeAchievementMapper;
import top.aiolife.record.pojo.entity.ExerciseRecordEntity;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.service.ITimeTrackerCategoryService;

/** 运动、时迹和跨模块成就。只读日期、分类与区间，按业务日期回算。 */
@Component
@RequiredArgsConstructor
public class ActivityAchievementSource implements AchievementSource {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final IExerciseRecordMapper exercise;
    private final ITimeRecordMapper time;
    private final ITimeTrackerCategoryService categories;
    private final AchievementMediaReader media;
    private final LifeAchievementMapper life;

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var tally = new AchievementTally();
        var training = trainingDays(userId, today);
        exercises(tally, training);
        timeRecords(tally, userId, today, LocalDateTime.now(ZONE));
        combinations(tally, userId, today, training.keySet());
        return tally.result();
    }

    private NavigableMap<LocalDate, Set<Long>> trainingDays(long userId, LocalDate today) {
        NavigableMap<LocalDate, Set<Long>> days = new TreeMap<>();
        exercise.selectList(
                new LambdaQueryWrapper<ExerciseRecordEntity>()
                        .select(ExerciseRecordEntity::getExerciseDate, ExerciseRecordEntity::getExerciseTypeId)
                        .eq(ExerciseRecordEntity::getUserId, userId)
                        .le(ExerciseRecordEntity::getExerciseDate, today)
                        .gt(ExerciseRecordEntity::getExerciseCount, 0)
                        .groupBy(ExerciseRecordEntity::getExerciseDate, ExerciseRecordEntity::getExerciseTypeId),
                ctx -> {
                    ExerciseRecordEntity row = ctx.getResultObject();
                    days.computeIfAbsent(row.getExerciseDate(), ignored -> new HashSet<>())
                            .add(row.getExerciseTypeId());
                });
        return days;
    }

    private static void exercises(AchievementTally tally, NavigableMap<LocalDate, Set<Long>> days) {
        tally.cumulative(days.keySet(), "20", "21", "22", "23");
        tally.streak(days.keySet(), "24", "25");
        tally.observe(null, 0, "27", "28");
        Map<Long, Integer> practiceDays = new HashMap<>();
        int qualifyingTypes = 0;
        LocalDate previous = null;
        LocalDate resumed = null;
        int comebackDays = 0;
        for (var entry : days.entrySet()) {
            LocalDate day = entry.getKey();
            if (previous == null || !previous.withDayOfMonth(1).equals(day.withDayOfMonth(1))) {
                practiceDays.clear();
                qualifyingTypes = 0;
            }
            for (Long type : entry.getValue()) {
                if (type != null && practiceDays.merge(type, 1, Integer::sum) == 3) {
                    qualifyingTypes++;
                }
            }
            tally.observe(day, qualifyingTypes, "27");
            // 两个运动日之间至少有 30 个完整空白日。恢复日是固定七天窗口的第 1 天。
            if (previous != null && ChronoUnit.DAYS.between(previous, day) > 30) {
                resumed = day;
                comebackDays = 0;
            }
            if (resumed != null && day.isBefore(resumed.plusDays(7))) {
                tally.observe(day, ++comebackDays, "28");
            }
            previous = day;
        }
    }

    void timeRecords(AchievementTally tally, long userId, LocalDate today, LocalDateTime now) {
        Map<Long, Long> roots = new HashMap<>();
        for (var category : categories.listUserCategories(userId)) {
            roots.put(category.getId(), category.getParentId() == null ? category.getId() : category.getParentId());
        }
        var summary = new TimeDays(roots, now);
        time.selectList(
                new LambdaQueryWrapper<TimeRecordEntity>()
                        .select(
                                TimeRecordEntity::getDate,
                                TimeRecordEntity::getStartMinute,
                                TimeRecordEntity::getEndMinute,
                                TimeRecordEntity::getCategoryId)
                        .eq(TimeRecordEntity::getUserId, userId)
                        .le(TimeRecordEntity::getDate, today)
                        .orderByAsc(TimeRecordEntity::getDate, TimeRecordEntity::getId),
                ctx -> summary.accept(tally, ctx.getResultObject()));
        summary.finish(tally);
    }

    /** 明细按日期升序流入，只保留当前这一天的分钟集合。 */
    private static final class TimeDays {
        private final Map<Long, Long> roots;
        private final LocalDateTime now;
        private final Set<LocalDate> days = new HashSet<>();
        private final BitSet covered = new BitSet(1440);
        private final Map<Long, BitSet> byRoot = new HashMap<>();
        private LocalDate day;

        TimeDays(Map<Long, Long> roots, LocalDateTime now) {
            this.roots = roots;
            this.now = now;
        }

        void accept(AchievementTally tally, TimeRecordEntity row) {
            LocalDate date = row.getDate();
            if (date.isAfter(now.toLocalDate())) {
                return;
            }
            int until = date.equals(now.toLocalDate()) ? now.getHour() * 60 + now.getMinute() : 1440;
            int start = row.getStartMinute();
            int endExclusive = Math.min(row.getEndMinute() + 1, until);
            if (start < 0 || endExclusive <= start) {
                return;
            }
            if (!date.equals(day)) {
                if (day != null) {
                    summarize(tally);
                }
                day = date;
                covered.clear();
                byRoot.clear();
            }
            covered.set(start, endExclusive);
            Long root = roots.get(row.getCategoryId());
            if (root != null) {
                byRoot.computeIfAbsent(root, ignored -> new BitSet(1440)).set(start, endExclusive);
            }
        }

        private void summarize(AchievementTally tally) {
            days.add(day);
            tally.observe(day, covered.cardinality(), "34");
            int count = 0;
            for (BitSet minutes : byRoot.values()) {
                if (minutes.cardinality() >= 15) {
                    count++;
                }
            }
            tally.observe(day, count, "35");
            if (day.getMonthValue() == 2 && day.getDayOfMonth() == 29) {
                tally.observe(day, 1, "64");
            }
        }

        void finish(AchievementTally tally) {
            if (day != null) {
                summarize(tally);
            }
            tally.cumulative(days, "29", "31", "32", "33");
            tally.streak(days, "30");
            tally.observe(null, 0, "34", "35", "64");
        }
    }

    private static final class Day {
        private boolean exercise;
        private boolean memo;
        private boolean task;
        private int minutes;
        private int books;
        private int movies;
    }

    private void combinations(AchievementTally tally, long userId, LocalDate today, Set<LocalDate> training) {
        var history = media.read(userId, today);
        Map<LocalDate, Day> days = new TreeMap<>();
        training.forEach(d -> days.computeIfAbsent(d, ignored -> new Day()).exercise = true);
        history.readingMinutes()
                .forEach((d, minutes) -> days.computeIfAbsent(d, ignored -> new Day()).minutes = minutes);
        history.finishedBooks().forEach(d -> days.computeIfAbsent(d, ignored -> new Day()).books++);
        history.finishedMovies().forEach(d -> days.computeIfAbsent(d, ignored -> new Day()).movies++);
        life.memoDays(userId, today).forEach(r -> days.computeIfAbsent(r.day(), ignored -> new Day()).memo = true);
        life.taskDays(userId, today).forEach(r -> days.computeIfAbsent(r.day(), ignored -> new Day()).task = true);

        tally.observe(null, 0, "26", "58", "59", "60", "61", "62");
        var activeWeeks = new WeeklyStreak();
        var balancedWeeks = new WeeklyStreak();
        LocalDate week = null;
        LocalDate month = null;
        int books = 0;
        int movies = 0;
        int exerciseDays = 0;
        int readingDays = 0;
        boolean film = false;
        boolean memo = false;
        boolean task = false;
        for (var entry : days.entrySet()) {
            LocalDate date = entry.getKey();
            Day day = entry.getValue();
            tally.observe(date, (day.minutes >= 30 ? 1 : 0) + (day.exercise ? 1 : 0), "58");
            tally.observe(date, (day.books > 0 ? 1 : 0) + (day.memo ? 1 : 0), "59");
            if (!date.withDayOfMonth(1).equals(month)) {
                month = date.withDayOfMonth(1);
                books = movies = 0;
            }
            books += day.books;
            movies += day.movies;
            tally.observe(date, Math.min(books, 2) + Math.min(movies, 4), "60");
            if (!date.with(DayOfWeek.MONDAY).equals(week)) {
                week = date.with(DayOfWeek.MONDAY);
                exerciseDays = readingDays = 0;
                film = memo = task = false;
            }
            if (day.exercise) {
                exerciseDays++;
            }
            if (day.minutes >= 15) {
                readingDays++;
            }
            film |= day.movies > 0;
            memo |= day.memo;
            task |= day.task;
            tally.observe(
                    date,
                    (exerciseDays > 0 ? 1 : 0)
                            + (readingDays > 0 ? 1 : 0)
                            + (film ? 1 : 0)
                            + (memo ? 1 : 0)
                            + (task ? 1 : 0),
                    "62");
            if (exerciseDays >= 3) {
                activeWeeks.reached(tally, week, date, "26");
                if (readingDays >= 3) {
                    balancedWeeks.reached(tally, week, date, "61");
                }
            }
        }
    }

    /** 每周只在首次凑齐条件的当天计入，不推迟到周日。 */
    private static final class WeeklyStreak {
        private LocalDate previous;
        private int weeks;

        void reached(AchievementTally tally, LocalDate monday, LocalDate date, String code) {
            if (monday.equals(previous)) {
                return;
            }
            weeks = monday.minusWeeks(1).equals(previous) ? weeks + 1 : 1;
            tally.observe(date, weeks, code);
            previous = monday;
        }
    }
}
