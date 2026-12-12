package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.IExerciseRecordMapper;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.pojo.query.ExerciseStatisticsQuery;
import top.aiolife.record.pojo.vo.ExerciseStatisticsPointVO;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Category;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Exercise;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Metric;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Reading;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.ReadingDay;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Time;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Workout;
import top.aiolife.scheduling.service.ScheduledJobRules;
import top.aiolife.sso.mapper.MessageMapper;
import top.aiolife.sso.pojo.entity.MessageEntity;

/** 每个账号独立生成并原子投递上一个完整自然周的分析。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyAnalysisJob {
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M月d日");
    private final WeeklyAnalysisService reports;
    private final MessageMapper messages;
    private final ITimeRecordMapper timeRecords;
    private final ITimeTrackerCategoryService categories;
    private final IExerciseRecordMapper exercises;
    private final UserDictDataService dictionaries;
    private final WereadStatsService weread;
    private final ObjectMapper json;

    public void sendPreviousWeek() {
        sendPreviousWeek(LocalDate.now(ScheduledJobRules.ZONE));
    }

    void sendPreviousWeek(LocalDate today) {
        LocalDate start = today.with(DayOfWeek.MONDAY).minusWeeks(1);
        long cursor = Long.MIN_VALUE;
        int failed = 0;
        while (true) {
            var recipients = messages.weeklyRecipients(cursor, start);
            if (recipients.isEmpty()) break;
            for (long userId : recipients) {
                try {
                    deliver(userId, start);
                } catch (RuntimeException | JsonProcessingException ex) {
                    failed++;
                    log.warn("周报投递失败，账号 {}，周起始 {}，异常 {}", userId, start, ex.getClass().getSimpleName());
                }
            }
            cursor = recipients.getLast();
        }
        if (failed > 0) throw new IllegalStateException("周报投递失败账号数 " + failed);
    }

    private void deliver(long userId, LocalDate start) throws JsonProcessingException {
        var sources = reports.sources(userId);
        if (!sources.any()) return;
        var report = new WeeklyAnalysisVO(period(start), period(start.minusWeeks(1)),
                sources.time() ? time(userId, start) : null,
                sources.exercise() ? exercise(userId, start) : null,
                sources.reading() ? reading(userId, start) : null);
        if (report.time() == null && report.exercise() == null && report.reading() == null) return;
        var message = new MessageEntity();
        message.setId(IdWorker.getId());
        message.setReceiverId(userId);
        message.setTitle("一周生活分析 · " + report.period());
        message.setContent(report.period() + " 的一周生活分析已生成");
        message.setWeeklyStart(start);
        message.setWeeklySnapshot(json.writeValueAsString(report));
        message.setCreateTime(LocalDateTime.now(ScheduledJobRules.ZONE));
        messages.deliverWeekly(message);
    }

    private static String period(LocalDate start) {
        LocalDate end = start.plusDays(6);
        return start.getYear() + "年" + MONTH_DAY.format(start) + "—"
                + (end.getYear() == start.getYear() ? "" : end.getYear() + "年") + MONTH_DAY.format(end);
    }

    private Time time(long userId, LocalDate start) {
        var rows = timeRecords.dailyCategoryTotals(userId, start.minusWeeks(1), start.plusWeeks(1));
        Map<Long, String> names = new HashMap<>();
        if (!rows.isEmpty()) {
            categories.listUserCategories(userId).forEach(c -> names.put(c.getId(), c.getName()));
        }
        Map<Long, int[]> totals = new HashMap<>();
        int current = 0;
        int previous = 0;
        for (var row : rows) {
            var pair = totals.computeIfAbsent(row.getCategoryId(), key -> new int[2]);
            int minutes = row.getDurationMinutes();
            if (row.getDate().isBefore(start)) {
                pair[1] += minutes;
                previous += minutes;
            } else {
                pair[0] += minutes;
                current += minutes;
            }
        }
        var parts = totals.entrySet().stream().map(entry -> {
            int[] pair = entry.getValue();
            return new Category(names.getOrDefault(entry.getKey(), "未分类"), pair[0], pair[1],
                    duration(pair[0]), change(pair[0] - pair[1]));
        }).sorted(Comparator.comparingInt(Category::minutes).reversed().thenComparing(Category::name)).toList();
        String insight = current == 0 ? "本期暂无时迹记录。"
                : "记录最多的是" + parts.getFirst().name() + "，共" + parts.getFirst().value() + "。";
        int delta = current - previous;
        return new Time(metric("时迹", duration(current), delta, duration(Math.abs(delta)), insight),
                current, previous, duration(previous), parts);
    }

    private Exercise exercise(long userId, LocalDate start) {
        var filters = new ExerciseStatisticsQuery();
        filters.setStartDate(start.minusWeeks(1).toString());
        filters.setEndDate(start.plusDays(6).toString());
        var grouped = exercises.selectStatisticsSummary(userId, filters).stream()
                .collect(Collectors.groupingBy(ExerciseStatisticsPointVO::getExerciseDate, TreeMap::new, Collectors.toList()));
        var current = grouped.tailMap(start);
        int delta = current.size() - grouped.headMap(start).size();
        Map<Long, String> names = new HashMap<>();
        if (!current.isEmpty()) {
            dictionaries.listUserVisibleDictData(userId, DictTypeEnum.EXERCISE_TYPE.getValue())
                    .forEach(d -> names.put(d.getId(), d.getDictLabel()));
        }
        var days = current.entrySet().stream().map(entry -> {
            var date = entry.getKey();
            String types = entry.getValue().stream().map(row -> names.getOrDefault(row.getExerciseTypeId(), "其他"))
                    .distinct().collect(Collectors.joining("、"));
            return new Workout(date.getDayOfWeek().getValue(), MONTH_DAY.format(date), types);
        }).toList();
        String insight;
        if (days.isEmpty()) insight = "本期暂无运动记录。";
        else if (days.size() == 7) insight = "这一周每天都有运动记录。";
        else if (current.containsKey(start.plusDays(5)) && current.containsKey(start.plusDays(6))) {
            insight = "周末两天都有运动记录。";
        } else {
            insight = days.stream().map(day -> "周" + "一二三四五六日".charAt(day.weekday() - 1))
                    .collect(Collectors.joining("、")) + "有运动记录。";
        }
        return new Exercise(metric("运动", days.size() + "天", delta, Math.abs(delta) + "天", insight), days);
    }

    private Reading reading(long userId, LocalDate start) {
        try {
            var stats = weread.completedWeek(userId, start);
            if (!stats.connected()) return null;
            var days = stats.buckets().stream().map(b -> new ReadingDay(b.label(), b.seconds(), seconds(b.seconds()))).toList();
            var peak = days.stream().max(Comparator.comparingInt(ReadingDay::seconds)).orElseThrow();
            String insight = peak.seconds() == 0 ? "本期暂无阅读记录。"
                    : peak.weekday() + "读得最久，共" + peak.value() + "。";
            int delta = stats.totalSeconds() - stats.previousTotalSeconds();
            return new Reading(metric("微信读书", seconds(stats.totalSeconds()), delta, seconds(Math.abs(delta)), insight), days);
        } catch (RuntimeException ex) {
            log.warn("周报阅读统计暂不可用，账号 {}，异常 {}", userId, ex.getClass().getSimpleName());
            return new Reading(new Metric("微信读书", "暂不可用", "", "", ""), List.of());
        }
    }

    private static Metric metric(String label, String value, int delta, String amount, String insight) {
        String change = delta == 0 ? "持平" : (delta > 0 ? "↑ " : "↓ ") + amount;
        return new Metric(label, value, change, comparison(delta, amount), insight);
    }

    private static String change(int minutes) {
        return comparison(minutes, duration(Math.abs(minutes)));
    }

    private static String comparison(int delta, String amount) {
        if (delta == 0) return "与上一周持平";
        return "比上一周" + (delta > 0 ? "多" : "少") + amount;
    }

    private static String seconds(int seconds) {
        return seconds > 0 && seconds < 60 ? "不足1分钟" : duration((int) Math.round(seconds / 60.0));
    }

    private static String duration(int minutes) {
        if (minutes < 60) return minutes + "分钟";
        return minutes / 60 + "小时" + (minutes % 60 == 0 ? "" : minutes % 60 + "分");
    }
}
