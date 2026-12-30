package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.mapper.AchievementMediaMapper;
import top.aiolife.record.mapper.AchievementMediaMapper.Completion;
import top.aiolife.record.mapper.AchievementMediaMapper.ReadingSpan;

/** 阅读、影视与跨模块成就共用的作品去重、日期和时长口径。 */
@Component
@RequiredArgsConstructor
public class AchievementMediaReader {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private final AchievementMediaMapper mapper;

    /** 完成日期按作品首次已知完成日升序排列，不同作品同一天完成时保留重复日期。 */
    public record MediaHistory(
            Map<LocalDate, Integer> readingMinutes, List<LocalDate> finishedBooks, List<LocalDate> finishedMovies) {}

    public MediaHistory read(long userId, LocalDate today) {
        Statistics stats = statistics(userId, today);
        return new MediaHistory(
                stats.minutes(),
                dated(stats.books().values()),
                dated(stats.films().values()));
    }

    record Work(String platform, String key, Long recordId) {
        static Work of(String platform, String key, long id) {
            return platform != null && !platform.isBlank() && key != null && !key.isBlank()
                    ? new Work(platform, key, null)
                    : new Work(null, null, id);
        }
    }

    record Statistics(
            Map<Work, LocalDate> books,
            Map<Work, LocalDate> films,
            Map<Work, LocalDate> series,
            LocalDate longRead,
            NavigableMap<LocalDate, Integer> minutes,
            List<LocalDate> nights,
            Map<Work, List<LocalDate>> bookDays) {}

    static List<LocalDate> dated(Collection<LocalDate> dates) {
        return dates.stream().filter(Objects::nonNull).sorted().toList();
    }

    Statistics statistics(long userId, LocalDate today) {
        return summarize(
                mapper.completions(userId, today),
                mapper.readingSpans(userId, today),
                LocalDateTime.now(BUSINESS_ZONE));
    }

    static Statistics summarize(List<Completion> completed, List<ReadingSpan> spans, LocalDateTime now) {
        Map<Work, LocalDate> books = new HashMap<>();
        Map<Work, LocalDate> films = new HashMap<>();
        Map<Work, LocalDate> series = new HashMap<>();
        LocalDate longRead = null;
        for (Completion row : completed) {
            Work key = Work.of(row.platform(), row.externalKey(), row.id());
            var works = switch (row.kind()) {
                case "book" -> books;
                case "film" -> films;
                case "series" -> series;
                default -> throw new IllegalArgumentException("未识别的作品类型");
            };
            LocalDate date = row.finishDate();
            LocalDate previous = works.get(key);
            if (previous == null || date != null && date.isBefore(previous)) {
                works.put(key, date);
            }
            if (works == books
                    && date != null
                    && row.startDate() != null
                    && ChronoUnit.DAYS.between(row.startDate(), date) >= 365
                    && (longRead == null || date.isBefore(longRead))) {
                longRead = date;
            }
        }

        NavigableMap<LocalDate, Integer> minutes = new TreeMap<>();
        List<LocalDate> nights = new ArrayList<>();
        Map<Work, List<LocalDate>> bookDays = new HashMap<>();
        // 查询按日期排序。只保留当天的分钟位图，跨书重叠的分钟在总时长中仅计一次。
        int i = 0;
        while (i < spans.size()) {
            LocalDate day = spans.get(i).date();
            int limit = day.isBefore(now.toLocalDate())
                    ? 1440
                    : day.isEqual(now.toLocalDate()) ? now.getHour() * 60 + now.getMinute() : 0;
            BitSet all = new BitSet(1440);
            Map<Work, BitSet> byBook = new HashMap<>();
            while (i < spans.size() && day.equals(spans.get(i).date())) {
                ReadingSpan span = spans.get(i++);
                int endExclusive = Math.min(limit, span.endMinute() + 1);
                if (endExclusive <= span.startMinute()) {
                    continue;
                }
                all.set(span.startMinute(), endExclusive);
                Work key = Work.of(span.platform(), span.externalKey(), span.id());
                byBook.computeIfAbsent(key, ignored -> new BitSet(1440)).set(span.startMinute(), endExclusive);
            }
            if (!all.isEmpty()) {
                minutes.put(day, all.cardinality());
            }
            if (all.get(21 * 60, 1440).cardinality() >= 15) {
                nights.add(day);
            }
            byBook.forEach((work, bits) -> {
                if (bits.cardinality() >= 10) {
                    bookDays.computeIfAbsent(work, ignored -> new ArrayList<>()).add(day);
                }
            });
        }
        return new Statistics(books, films, series, longRead, minutes, nights, bookDays);
    }
}
