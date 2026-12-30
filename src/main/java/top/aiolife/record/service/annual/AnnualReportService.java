package top.aiolife.record.service.annual;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.AnnualReportMapper;
import top.aiolife.record.mapper.AnnualReportMapper.Completion;
import top.aiolife.record.mapper.AnnualReportMapper.Daily;
import top.aiolife.record.mapper.AnnualReportMapper.Period;
import top.aiolife.record.pojo.vo.AnnualReportVO;
import top.aiolife.record.pojo.vo.AnnualReportVO.Category;
import top.aiolife.record.pojo.vo.AnnualReportVO.Exercise;
import top.aiolife.record.pojo.vo.AnnualReportVO.Footprints;
import top.aiolife.record.pojo.vo.AnnualReportVO.Items;
import top.aiolife.record.pojo.vo.AnnualReportVO.Moment;
import top.aiolife.record.pojo.vo.AnnualReportVO.Time;
import top.aiolife.record.pojo.vo.AnnualReportVO.Works;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.annual.AnnualReportAccess.Scope;
import top.aiolife.record.service.annual.AnnualReportAccess.Source;

/** 每次打开按本人当前有效记录生成，不持久化年报，不请求外部平台。 */
@Service
@RequiredArgsConstructor
public class AnnualReportService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final AnnualReportAccess access;
    private final AnnualReportMapper mapper;
    private final ITimeTrackerCategoryService categories;
    private final UserDictDataService dictionaries;

    @Transactional(readOnly = true)
    public AnnualReportVO get(long userId, Integer year) {
        return report(userId, year, LocalDateTime.now(ZONE));
    }

    AnnualReportVO report(long userId, Integer requestedYear, LocalDateTime now) {
        int year = requestedYear == null ? now.getYear() : requestedYear;
        if (year < 1900 || year > now.getYear()) {
            throw new IllegalArgumentException("年份须在 1900 年至当年之间");
        }
        boolean current = year == now.getYear();
        var from = LocalDate.of(year, 1, 1);
        var through = current ? now.toLocalDate() : LocalDate.of(year, 12, 31);
        var until = current ? now : through.plusDays(1).atStartOfDay();
        var period =
                new Period(userId, from, through, until, current ? now.getHour() * 60 + now.getMinute() - 1 : 1439);
        var scope = access.resolve(userId);
        var calendar = new Calendar(period, scope);
        var time = scope.allowed().contains(Source.TIME) ? time(calendar) : null;
        var exercise = scope.allowed().contains(Source.EXERCISE) ? exercise(calendar) : null;
        var books = calendar.works(Source.BOOK, mapper::books);
        var movies = calendar.works(Source.MOVIE, mapper::movies);
        int thoughts = calendar.total(Source.THOUGHT, mapper::thoughts);
        int memos = calendar.total(Source.MEMO, mapper::memos);
        int tasks = calendar.total(Source.TASK, mapper::tasks);
        int goals = calendar.total(Source.GOAL, mapper::goals);
        int events = calendar.total(Source.EVENT, mapper::events);
        int milestones = calendar.total(Source.MILESTONE, mapper::milestones);
        var devices = calendar.items(Source.DEVICE, mapper::devices);
        var clothes = calendar.items(Source.CLOTHING, mapper::clothes);
        int outfits = calendar.total(Source.OUTFIT, mapper::outfits);
        var household = calendar.items(Source.HOUSEHOLD, mapper::household);
        int memberships = calendar.total(Source.MEMBERSHIP, mapper::memberships);
        var footprints = scope.allowed().contains(Source.FOOTPRINT) ? footprints(calendar) : null;
        int statusDays = calendar.total(Source.STATUS, mapper::statuses);
        int honors = calendar.total(Source.HONOR, mapper::honors);
        var days = calendar.days;
        int[] months = new int[12];
        LocalDate previous = null;
        LocalDate streakStart = null;
        int streak = 0;
        int longest = 0;
        Moment first = null;
        Moment moment = null;
        for (var entry : days.entrySet()) {
            var date = entry.getKey();
            months[date.getMonthValue() - 1]++;
            streak = previous != null && previous.plusDays(1).equals(date) ? streak + 1 : 1;
            if (streak > longest) {
                longest = streak;
                streakStart = date.minusDays(streak - 1);
            }
            previous = date;
            boolean most = entry.getValue().size()
                    > (moment == null ? 1 : moment.sources().size());
            if (first == null || most) {
                var day = new Moment(
                        date,
                        entry.getValue().stream()
                                .map(s -> s.name().toLowerCase(Locale.ROOT))
                                .toList());
                if (first == null) {
                    first = day;
                }
                if (most) {
                    moment = day;
                }
            }
        }
        return new AnnualReportVO(
                year,
                now.getYear(),
                through,
                days.size(),
                Arrays.stream(months).boxed().toList(),
                first,
                longest,
                streakStart,
                moment,
                time,
                exercise,
                books,
                movies,
                thoughts,
                memos,
                tasks,
                goals,
                events,
                milestones,
                devices,
                clothes,
                outfits,
                household,
                memberships,
                footprints,
                statusDays,
                honors,
                scope.lockedMenuPath(),
                scope.expiresInMillis());
    }

    private Footprints footprints(Calendar calendar) {
        var rows = mapper.footprints(calendar.period);
        if (rows.isEmpty()) {
            return null;
        }
        int count = 0;
        int cities = 0;
        for (var row : rows) {
            calendar.add(row.day(), Source.FOOTPRINT);
            count = Math.addExact(count, row.total());
            cities = Math.addExact(cities, row.cities());
        }
        return new Footprints(count, cities);
    }

    private Time time(Calendar calendar) {
        var rows = mapper.time(calendar.period);
        if (rows.isEmpty()) {
            return null;
        }
        Map<Long, Long> roots = new HashMap<>();
        Map<Long, String> names = new HashMap<>();
        for (var category : categories.listUserCategories(calendar.period.userId())) {
            if (StringUtils.hasText(category.getName())) {
                names.put(category.getId(), category.getName());
            }
            roots.put(category.getId(), category.getParentId() == null ? category.getId() : category.getParentId());
        }
        var dates = new HashSet<LocalDate>();
        Map<Long, Integer> totals = new HashMap<>();
        int minutes = 0;
        for (var row : rows) {
            calendar.add(row.day(), Source.TIME);
            dates.add(row.day());
            minutes += row.minutes();
            // 已删除的父级、缺少名称的分类和无分类时迹合并在同一个「未分类」里。
            Long root = roots.get(row.categoryId());
            totals.merge(names.containsKey(root) ? root : null, row.minutes(), Integer::sum);
        }
        var top = totals.entrySet().stream()
                .map(e -> new Category(names.getOrDefault(e.getKey(), "未分类"), e.getValue()))
                .sorted(Comparator.comparingInt(Category::minutes).reversed().thenComparing(Category::name))
                .limit(5)
                .toList();
        return new Time(dates.size(), minutes, top);
    }

    private Exercise exercise(Calendar calendar) {
        var rows = mapper.exercise(calendar.period);
        if (rows.isEmpty()) {
            return null;
        }
        var dates = new HashSet<LocalDate>();
        Map<Long, Integer> types = new HashMap<>();
        for (var row : rows) {
            calendar.add(row.day(), Source.EXERCISE);
            dates.add(row.day());
            if (row.typeId() != null) {
                types.merge(row.typeId(), 1, Integer::sum);
            }
        }
        var favorite =
                dictionaries
                        .listUserVisibleDictData(calendar.period.userId(), DictTypeEnum.EXERCISE_TYPE.getValue(), true)
                        .stream()
                        .filter(item -> types.containsKey(item.getId()) && StringUtils.hasText(item.getDictLabel()))
                        .max(Comparator.comparingInt(item -> types.get(item.getId())))
                        .orElse(null);
        return new Exercise(
                dates.size(),
                favorite == null ? null : favorite.getDictLabel(),
                favorite == null ? 0 : types.get(favorite.getId()));
    }

    /** 仅保留至多 366 个日期和每天的来源集合，相同日期的跨业务记录不会重复计天。 */
    private static final class Calendar {
        private final TreeMap<LocalDate, EnumSet<Source>> days = new TreeMap<>();
        private final Period period;
        private final Scope scope;

        Calendar(Period period, Scope scope) {
            this.period = period;
            this.scope = scope;
        }

        void add(LocalDate date, Source source) {
            days.computeIfAbsent(date, ignored -> EnumSet.noneOf(Source.class)).add(source);
        }

        int total(Source source, Function<Period, List<Daily>> query) {
            if (!scope.allowed().contains(source)) {
                return 0;
            }
            int total = 0;
            for (var row : query.apply(period)) {
                add(row.day(), source);
                total = Math.addExact(total, row.total());
            }
            return total;
        }

        Works works(Source source, Function<Period, List<Completion>> query) {
            var summary = summarize(source, query);
            return summary == null ? null : new Works(summary.total(), summary.day(), summary.firstTitle());
        }

        Items items(Source source, Function<Period, List<Completion>> query) {
            var summary = summarize(source, query);
            return summary == null ? null : new Items(summary.total(), summary.day(), summary.firstTitle());
        }

        private Completion summarize(Source source, Function<Period, List<Completion>> query) {
            if (!scope.allowed().contains(source)) {
                return null;
            }
            var rows = query.apply(period);
            if (rows.isEmpty()) {
                return null;
            }
            int count = 0;
            for (var row : rows) {
                add(row.day(), source);
                count = Math.addExact(count, row.total());
            }
            return new Completion(rows.getFirst().day(), count, rows.getFirst().firstTitle());
        }
    }
}
