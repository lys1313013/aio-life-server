package top.aiolife.record.service.achievement;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.YearMonth;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.mapper.AchievementMediaMapper;
import top.aiolife.record.mapper.AchievementMediaMapper.RankingItem;
import top.aiolife.record.service.achievement.AchievementMediaReader.Statistics;
import top.aiolife.record.service.achievement.AchievementMediaReader.Work;

/** 本地书籍、影视、豆瓣榜单及相关的隐藏成就。 */
@Component
@RequiredArgsConstructor
public class MediaAchievementSource implements AchievementSource {
    private static final String[] BOOK_RANKING = {"67", "68", "05", "69", "70", "71"};
    private static final String[] MOVIE_RANKING = {"72", "73", "14", "74", "15", "16"};
    private final AchievementMediaReader reader;
    private final AchievementMediaMapper mapper;

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        Statistics stats = reader.statistics(userId, today);
        AchievementTally tally = new AchievementTally();
        List<LocalDate> books = completed(tally, stats.books().values(), "01", "02", "03", "04");
        List<LocalDate> films = completed(tally, stats.films().values(), "11", "12", "13");
        completed(tally, stats.series().values(), "19");
        monthly(tally, books, "09");
        monthly(tally, films, "18");
        reading(tally, stats);
        movieDays(tally, films);
        LocalDate newYear = books.stream()
                .filter(day -> MonthDay.from(day).equals(MonthDay.of(1, 1)))
                .findFirst()
                .orElse(null);
        tally.observe(newYear, newYear == null ? 0 : 1, "63");
        tally.observe(stats.longRead(), stats.longRead() == null ? 0 : 1, "65");
        rank(tally, stats, mapper.rankings());
        return tally.result();
    }

    /** 缺失日期的完成记录只计入累计值，不进入连续、同日或跨模块统计。 */
    private static List<LocalDate> completed(AchievementTally tally, Collection<LocalDate> dates, String... codes) {
        List<LocalDate> known = AchievementMediaReader.dated(dates);
        for (String code : codes) {
            int target = AchievementCatalog.get(code).target();
            LocalDate reached = known.size() < target ? null : known.get(target - 1);
            tally.observe(reached, dates.size(), code);
        }
        return known;
    }

    private static void monthly(AchievementTally tally, List<LocalDate> dates, String code) {
        YearMonth last = null;
        int streak = 0;
        tally.observe(null, 0, code);
        for (LocalDate day : dates) {
            YearMonth month = YearMonth.from(day);
            if (month.equals(last)) {
                continue;
            }
            streak = month.minusMonths(1).equals(last) ? streak + 1 : 1;
            tally.observe(day, streak, code);
            last = month;
        }
    }

    private static void reading(AchievementTally tally, Statistics stats) {
        tally.streak(
                stats.minutes().entrySet().stream()
                        .filter(day -> day.getValue() >= 15)
                        .map(Map.Entry::getKey)
                        .toList(),
                "06");
        tally.cumulative(stats.nights(), "07");
        tally.observe(null, 0, "08", "10");
        int total = 0;
        for (var day : stats.minutes().entrySet()) {
            total = Math.addExact(total, day.getValue());
            tally.observe(day.getKey(), total, "08");
        }
        stats.bookDays().forEach((book, dates) -> {
            LocalDate finish = stats.books().get(book);
            if (finish == null) {
                return;
            }
            for (int i = 0; i < dates.size(); i++) {
                LocalDate day = dates.get(i);
                tally.observe(day.isAfter(finish) ? day : finish, i + 1, "10");
            }
        });
    }

    private static void movieDays(AchievementTally tally, List<LocalDate> dates) {
        tally.observe(null, 0, "17", "66");
        LocalDate previous = null;
        int count = 0;
        for (LocalDate day : dates) {
            if (day.getDayOfWeek() == DayOfWeek.SUNDAY && day.minusDays(1).equals(previous)) {
                tally.observe(day, 1, "66");
            }
            count = day.equals(previous) ? count + 1 : 1;
            tally.observe(day, count, "17");
            previous = day;
        }
    }

    /** 同一榜单的不同期次各自计算，取最佳进度和最早达成日。未完成同步的榜单不写零覆盖已有进度。 */
    private static void rank(AchievementTally tally, Statistics stats, List<RankingItem> items) {
        var editions = items.stream().collect(Collectors.groupingBy(RankingItem::listId));
        for (var edition : editions.values()) {
            if (edition.size() != 250) {
                continue;
            }
            Set<Work> keys = new HashSet<>();
            for (RankingItem item : edition) {
                keys.add(new Work("douban", item.externalKey(), null));
            }
            if (keys.size() != 250) {
                continue;
            }
            boolean book = "book_top250".equals(edition.getFirst().listKey());
            var works = book ? stats.books() : stats.films();
            completed(
                    tally,
                    keys.stream().filter(works::containsKey).map(works::get).toList(),
                    book ? BOOK_RANKING : MOVIE_RANKING);
        }
    }
}
