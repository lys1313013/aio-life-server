package top.aiolife.record.service.achievement;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import top.aiolife.record.mapper.AchievementDayMapper;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.CodingPlatformService;
import top.aiolife.record.service.IUserThirdPartyAccountService;

/** 题数采用力扣个人主页的去重结果，仅用成功提交明细证明通过日期。 */
@Component
@RequiredArgsConstructor
public class LeetcodeAchievementSource implements ExternalAchievementSource {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final IUserThirdPartyAccountService bindings;
    private final CodingPlatformService client;
    private final AchievementDayMapper days;

    @Override
    public String platform() {
        return "leetcode";
    }

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var account = bindings.getBindByUserIdAndPlatform(userId, platform());
        String key = AchievementAccount.key(account);
        if (key == null) {
            return Map.of();
        }

        var counts = new AchievementTally();
        readCounts(fetch(account, "profile"), counts);
        var result = new HashMap<>(counts.result());
        JsonNode submissions = fetch(account, "recent");
        if (submissions != null && submissions.path("recentACSubmissions").isArray()) {
            var observed = acceptedDays(submissions.path("recentACSubmissions"), today);
            if (!observed.isEmpty()) {
                days.recordDays(userId, platform(), key, observed.stream().toList());
            }
            var history = days.listDays(userId, platform(), key);
            history.stream().filter(day -> !day.isAfter(today)).forEach(observed::add);
            if (!observed.isEmpty()) {
                var streak = new AchievementTally();
                streak.streak(observed, "98", "99", "100", "101");
                streak.result()
                        .forEach((code, value) -> result.put(
                                code, new AchievementProgress(value.current(), value.reachedOn(), observed.first())));
            } else if (submissions.path("recentACSubmissions").isEmpty()
                    && counts.result().containsKey("91")
                    && counts.result().get("91").current() == 0) {
                counts.streak(observed, "98", "99", "100", "101");
                result.putAll(counts.result());
            }
        }
        if (result.isEmpty()) {
            throw new IllegalStateException("LeetCode 暂无可核验的解题数据");
        }
        return result;
    }

    private JsonNode fetch(UserThirdPartyAccountEntity account, String section) {
        try {
            return client.leetcodeForBinding(account, section);
        } catch (IllegalStateException unavailable) {
            // 个人主页与近期通过记录为独立接口，部分不可用时保留对应指标的历史值。
            return null;
        }
    }

    private static void readCounts(JsonNode profile, AchievementTally tally) {
        if (profile == null) {
            return;
        }
        JsonNode rows = profile.at("/userProfileUserQuestionProgress/numAcceptedQuestions");
        if (!rows.isArray()) {
            return;
        }
        Map<String, Integer> byDifficulty = new HashMap<>();
        for (JsonNode row : rows) {
            String difficulty = row.path("difficulty").asString("").toUpperCase(Locale.ROOT);
            if (!"EASY".equals(difficulty) && !"MEDIUM".equals(difficulty) && !"HARD".equals(difficulty)) {
                continue;
            }
            JsonNode count = row.path("count");
            if (!count.isIntegralNumber() || !count.canConvertToInt() || count.intValue() < 0) {
                continue;
            }
            if (byDifficulty.putIfAbsent(difficulty, count.intValue()) != null) {
                return;
            }
        }
        if (byDifficulty.containsKey("HARD")) {
            tally.observe(null, byDifficulty.get("HARD"), "102", "103", "104");
        }
        if (byDifficulty.size() == 3) {
            int accepted = Math.toIntExact(
                    byDifficulty.values().stream().mapToLong(Integer::longValue).sum());
            tally.observe(null, accepted, "91", "92", "93", "94", "95", "96", "97");
        }
    }

    private static TreeSet<LocalDate> acceptedDays(JsonNode entries, LocalDate today) {
        var observed = new TreeSet<LocalDate>();
        for (JsonNode entry : entries) {
            if (entry.path("submissionId").asString("").isBlank()) {
                continue;
            }
            try {
                long seconds = Long.parseLong(entry.path("submitTime").asString(""));
                if (seconds <= 0) {
                    continue;
                }
                LocalDate day = Instant.ofEpochSecond(seconds).atZone(ZONE).toLocalDate();
                if (!day.isAfter(today)) {
                    observed.add(day);
                }
            } catch (DateTimeException | NumberFormatException invalidTime) {
                // 丢弃时间缺失的单条记录，不能拿同步日期代替通过日期。
            }
        }
        return observed;
    }
}
