package top.aiolife.record.service.achievement;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.client.ShanbayOpenApiClient;
import top.aiolife.record.mapper.AchievementDayMapper;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.IUserThirdPartyAccountService;

/** 扇贝只提供当前任务。仅复查今天已经确认存在的词书任务，后台不会主动生成新任务。 */
@Slf4j
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ShanbayAchievementSource implements ExternalAchievementSource {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final IUserThirdPartyAccountService accounts;
    private final ShanbayOpenApiClient client;
    private final AchievementDayMapper evidence;
    private final RedisUtil redis;
    private final Clock clock;

    @Autowired
    public ShanbayAchievementSource(
            IUserThirdPartyAccountService accounts,
            ShanbayOpenApiClient client,
            AchievementDayMapper evidence,
            RedisUtil redis) {
        this(accounts, client, evidence, redis, Clock.system(ZONE));
    }

    @Override
    public String platform() {
        return "shanbay";
    }

    /** 首页收到有效响应时采集当日证据。任务未完成时仅保留当天可复查的词书标记。 */
    public void observe(
            long userId, UserThirdPartyAccountEntity binding, String bookId, LocalDate day, boolean finished) {
        String key = AchievementAccount.key(binding);
        if (key == null || !day.equals(LocalDate.now(clock))) {
            return;
        }
        try {
            if (finished) {
                evidence.recordDays(userId, platform(), key, List.of(day));
                redis.delete(taskKey(userId, key, day));
            } else {
                redis.set(taskKey(userId, key, day), bookId, 1, TimeUnit.DAYS);
            }
        } catch (RuntimeException ex) {
            // 采集失败不能影响首页原有打卡结果，也不记录外部响应或账号信息。
            log.warn("记录扇贝打卡证据失败，userId={}", userId);
        }
    }

    private static String taskKey(long userId, String key, LocalDate day) {
        return "achievement:shanbay:task:" + userId + ":" + key + ":" + day;
    }

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var binding = accounts.getBindByUserIdAndPlatform(userId, platform());
        var key = AchievementAccount.key(binding);
        if (key == null || !StringUtils.hasText(binding.getAccessToken())) {
            return Map.of();
        }
        recheckStartedTask(userId, binding.getAccessToken(), key, today);
        List<LocalDate> dates = evidence.listDays(userId, platform(), key).stream()
                .filter(day -> !day.isAfter(today))
                .toList();
        if (dates.isEmpty()) {
            return Map.of();
        }
        var tally = new AchievementTally();
        tally.streak(dates, "137", "138", "139", "140", "141", "142", "143");
        tally.cumulative(dates, "144", "145", "146", "147", "148", "149", "150");
        var result = new HashMap<String, AchievementProgress>();
        tally.result()
                .forEach((code, progress) -> result.put(
                        code, new AchievementProgress(progress.current(), progress.reachedOn(), dates.getFirst())));
        return result;
    }

    private void recheckStartedTask(long userId, String token, String key, LocalDate today) {
        String redisKey = taskKey(userId, key, today);
        String book = redis.get(redisKey);
        if (book == null || !book.matches("[a-z]+")) {
            return;
        }
        if (client.currentBookId(token).filter(book::equals).isEmpty()) {
            return;
        }
        // 避开跨日窗口，防止前一日标记触发次日任务或错误记录日期。
        var now = ZonedDateTime.now(clock);
        if (!today.equals(now.toLocalDate())
                || !today.equals(now.plusSeconds(30).toLocalDate())) {
            return;
        }
        var status = client.todayProgress(token, book);
        if (status.isPresent() && status.get().finished() && today.equals(LocalDate.now(clock))) {
            evidence.recordDays(userId, platform(), key, List.of(today));
            redis.delete(redisKey);
        }
    }
}
