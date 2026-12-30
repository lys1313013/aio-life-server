package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.client.DuolingoClient;
import top.aiolife.record.mapper.AchievementDayMapper;
import top.aiolife.record.service.IUserThirdPartyAccountService;

/** 以连胜结束日作为单日打卡证据。不从连胜长度倒推日期，防止把保护日计入累计学习。 */
@Component
@RequiredArgsConstructor
public class DuolingoAchievementSource implements ExternalAchievementSource {
    private final IUserThirdPartyAccountService accounts;
    private final DuolingoClient client;
    private final AchievementDayMapper evidence;

    @Override
    public String platform() {
        return "duolingo";
    }

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var binding = accounts.getBindByUserIdAndPlatform(userId, platform());
        String key = AchievementAccount.key(binding);
        if (key == null) {
            return Map.of();
        }
        var streak = client.getStreak(binding.getPlatformUsername())
                .orElseThrow(() -> new IllegalStateException("多邻国公开账号不可用"));
        if (streak.endDate() != null && streak.endDate().isAfter(today)) {
            throw new IllegalStateException("多邻国连胜结束日期在未来");
        }
        if (streak.days() > 0 && streak.endDate() != null) {
            evidence.recordCounts(userId, platform(), key, Map.of(streak.endDate(), streak.days()));
        }
        var history = evidence.listCounts(userId, platform(), key).stream()
                .filter(row -> !row.getActivityDate().isAfter(today))
                .toList();
        var result = new LinkedHashMap<String, AchievementProgress>();
        int best = streak.days();
        for (var row : history) {
            best = Math.max(best, row.getActivityCount());
        }
        for (int i = 123; i <= 129; i++) {
            String code = Integer.toString(i);
            int target = AchievementCatalog.get(code).target();
            LocalDate reachedOn = null;
            for (var row : history) {
                // 首次看到的快照已经超过门槛时，无法确定具体日期。
                if (row.getActivityCount() >= target) {
                    if (row.getActivityCount() == target) {
                        reachedOn = row.getActivityDate();
                    }
                    break;
                }
            }
            result.put(code, new AchievementProgress(best, reachedOn));
        }
        if (!history.isEmpty()) {
            for (int i = 130; i <= 136; i++) {
                String code = Integer.toString(i);
                int target = AchievementCatalog.get(code).target();
                LocalDate reachedOn =
                        history.size() >= target ? history.get(target - 1).getActivityDate() : null;
                result.put(
                        code,
                        new AchievementProgress(
                                history.size(), reachedOn, history.getFirst().getActivityDate()));
            }
        }
        return result;
    }
}
