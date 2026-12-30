package top.aiolife.record.service.achievement;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import top.aiolife.record.client.GithubAchievementClient;
import top.aiolife.record.mapper.AchievementDayMapper;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.IUserThirdPartyAccountService;

/** 提交、年度贡献、原创项目分别取证。同一自然年贡献不能与其他年度累加。 */
@Component
@RequiredArgsConstructor
public class GithubAchievementSource implements ExternalAchievementSource {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String COMMITS = "github_commit";
    private static final int PAGE_SIZE = 100;
    private static final int SEARCH_LIMIT = 1000;
    private static final Set<String> OPEN_LICENSES = Set.of(
            "MIT",
            "Apache-2.0",
            "BSD-2-Clause",
            "BSD-3-Clause",
            "0BSD",
            "MIT-0",
            "MPL-2.0",
            "ISC",
            "EPL-1.0",
            "EPL-2.0",
            "EUPL-1.2",
            "BSL-1.0",
            "OFL-1.1",
            "Unlicense",
            "Zlib",
            "BSD-3-Clause-Clear",
            "AFL-3.0",
            "Artistic-2.0",
            "MulanPSL-2.0",
            "PostgreSQL",
            "NCSA",
            "OSL-3.0",
            "AGPL-3.0",
            "AGPL-3.0-only",
            "AGPL-3.0-or-later",
            "GPL-2.0",
            "GPL-2.0-only",
            "GPL-2.0-or-later",
            "GPL-3.0",
            "GPL-3.0-only",
            "GPL-3.0-or-later",
            "LGPL-2.1",
            "LGPL-2.1-only",
            "LGPL-2.1-or-later",
            "LGPL-3.0",
            "LGPL-3.0-only",
            "LGPL-3.0-or-later");
    private final IUserThirdPartyAccountService bindings;
    private final GithubAchievementClient client;
    private final AchievementDayMapper days;

    @Override
    public String platform() {
        return "github";
    }

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var account = bindings.getBindByUserIdAndPlatform(userId, platform());
        String key = AchievementAccount.key(account);
        if (key == null) {
            return Map.of();
        }

        // 平台调度预算为 30 秒，给最后一次在途请求与持久化预留余量。
        long deadline = System.nanoTime() + Duration.ofSeconds(22).toNanos();
        var result = new HashMap<String, AchievementProgress>();
        JsonNode profile = client.profile(account);
        if (profile != null) {
            readContributions(account, today, profile, result, deadline);
            readProjects(account, profile.path("id").asString(""), result, deadline);
        }
        readCommits(userId, key, account, today, result, deadline);
        if (result.isEmpty()) {
            throw new IllegalStateException("GitHub 暂无可核验的活动数据");
        }
        return result;
    }

    private static boolean withinBudget(long deadline) {
        return !Thread.currentThread().isInterrupted() && System.nanoTime() < deadline;
    }

    private void readCommits(
            long userId,
            String key,
            UserThirdPartyAccountEntity account,
            LocalDate today,
            Map<String, AchievementProgress> result,
            long deadline) {
        var history = new TreeMap<LocalDate, Integer>();
        for (var row : days.listCounts(userId, COMMITS, key)) {
            if (!row.getActivityDate().isAfter(today)) {
                history.put(row.getActivityDate(), row.getActivityCount());
            }
        }
        // 搜索只允许取前千条。按时间正序补齐，从上轮最后一天重读，跨页按 SHA 去重。
        LocalDate from = history.isEmpty() ? null : history.lastKey();
        if (from != null && history.get(from) >= SEARCH_LIMIT) {
            from = from.plusDays(1);
        }
        var seen = new HashSet<String>();
        var observed = new TreeMap<LocalDate, Integer>();
        boolean complete = false;
        for (int page = 1; page <= SEARCH_LIMIT / PAGE_SIZE && withinBudget(deadline); page++) {
            JsonNode search = client.commits(account, from, page);
            if (search == null || !search.path("items").isArray()) {
                break;
            }
            JsonNode items = search.path("items");
            for (JsonNode item : items) {
                String author = item.at("/author/login").asString("");
                String sha = item.path("sha").asString("");
                if (!account.getPlatformUsername().strip().equalsIgnoreCase(author) || sha.isBlank()) {
                    continue;
                }
                try {
                    LocalDate day = Instant.parse(
                                    item.at("/commit/committer/date").asString(""))
                            .atZone(ZONE)
                            .toLocalDate();
                    if (day.isAfter(today) || (from != null && day.isBefore(from)) || !seen.add(sha)) {
                        continue;
                    }
                    observed.merge(day, 1, Integer::sum);
                } catch (DateTimeParseException invalid) {
                    // 无法确认提交日期时不把同步日期算作提交日。
                }
            }
            if (search.path("incomplete_results").asBoolean(false)) {
                break;
            }
            if (items.size() < PAGE_SIZE) {
                complete = (page - 1) * PAGE_SIZE + items.size()
                        >= search.path("total_count").asLong(Long.MAX_VALUE);
                break;
            }
        }
        if (observed.isEmpty() && !complete) {
            return;
        }
        if (!observed.isEmpty()) {
            days.recordCounts(userId, COMMITS, key, observed);
            observed.forEach((day, count) -> history.merge(day, count, Math::max));
        }
        var tally = new AchievementTally();
        int total = 0;
        tally.observe(null, 0, "75", "76", "77", "78", "79");
        for (var row : history.entrySet()) {
            total = Math.addExact(total, row.getValue());
            tally.observe(row.getKey(), total, "75", "76", "77", "78", "79");
        }
        tally.streak(history.keySet(), "84", "85", "86", "87");
        append(result, tally, history.isEmpty() ? null : history.firstKey());
    }

    private void readContributions(
            UserThirdPartyAccountEntity account,
            LocalDate today,
            JsonNode profile,
            Map<String, AchievementProgress> result,
            long deadline) {
        JsonNode years = profile.at("/contributionsCollection/contributionYears");
        if (!years.isArray()) {
            return;
        }
        var available = new TreeSet<Integer>();
        available.add(today.getYear());
        for (JsonNode year : years) {
            if (year.isInt() && year.intValue() >= 2008 && year.intValue() <= today.getYear()) {
                available.add(year.intValue());
            }
        }
        // 使用指定年份的日期明细，不使用首页默认滚动一年的 totalContributions。
        var ordered = available.stream().toList();
        var dates = new TreeMap<LocalDate, Integer>();
        for (int start = 0; start < ordered.size() && withinBudget(deadline); start += 5) {
            var batch = ordered.subList(start, Math.min(start + 5, ordered.size()));
            JsonNode calendars = client.calendars(account, batch);
            if (calendars == null) {
                return;
            }
            for (int year : batch) {
                JsonNode weeks = calendars.at("/y" + year + "/contributionCalendar/weeks");
                if (!weeks.isArray() || weeks.isEmpty()) {
                    return;
                }
                for (JsonNode week : weeks) {
                    if (!week.path("contributionDays").isArray()) {
                        return;
                    }
                    for (JsonNode day : week.path("contributionDays")) {
                        try {
                            LocalDate date = LocalDate.parse(day.path("date").asString(""));
                            JsonNode count = day.path("contributionCount");
                            if (!count.isInt() || count.intValue() < 0) {
                                return;
                            }
                            if (date.getYear() == year && !date.isAfter(today)) {
                                dates.put(date, count.intValue());
                            }
                        } catch (DateTimeParseException invalid) {
                            return;
                        }
                    }
                }
            }
        }
        if (dates.isEmpty()) {
            return;
        }
        var tally = new AchievementTally();
        var totals = new HashMap<Integer, Integer>();
        dates.forEach((date, count) ->
                tally.observe(date, totals.merge(date.getYear(), count, Math::addExact), "80", "81", "82", "83"));
        append(result, tally, dates.firstKey());
    }

    private void readProjects(
            UserThirdPartyAccountEntity account,
            String author,
            Map<String, AchievementProgress> result,
            long deadline) {
        if (author.isBlank()) {
            return;
        }
        var repositories = new HashSet<String>();
        String after = null;
        boolean complete = false;
        while (withinBudget(deadline)) {
            JsonNode response = client.projects(account, author, after);
            if (response == null) {
                break;
            }
            JsonNode connection = response.path("repositories");
            if (!connection.path("nodes").isArray()) {
                break;
            }
            for (JsonNode repo : connection.path("nodes")) {
                String id = repo.path("id").asString("");
                if (!id.isBlank()
                        && author.equals(repo.at("/owner/id").asString(""))
                        && !repo.path("isFork").asBoolean(true)
                        && !repo.path("isPrivate").asBoolean(true)
                        && OPEN_LICENSES.contains(repo.at("/licenseInfo/spdxId").asString(""))
                        && !repo.at("/defaultBranchRef/target/history/nodes/0/oid")
                                .asString("")
                                .isBlank()) {
                    repositories.add(id);
                }
            }
            if (connection.at("/pageInfo/hasNextPage").isBoolean()
                    && !connection.at("/pageInfo/hasNextPage").booleanValue()) {
                complete = true;
                break;
            }
            String cursor = connection.at("/pageInfo/endCursor").asString("");
            if (cursor.isBlank() || cursor.equals(after)) {
                break;
            }
            after = cursor;
        }
        for (String code : new String[] {"88", "89", "90"}) {
            if (complete || repositories.size() >= AchievementCatalog.get(code).target()) {
                result.put(code, new AchievementProgress(repositories.size(), null));
            }
        }
    }

    private static void append(Map<String, AchievementProgress> result, AchievementTally tally, LocalDate since) {
        tally.result()
                .forEach((code, value) ->
                        result.put(code, new AchievementProgress(value.current(), value.reachedOn(), since)));
    }
}
