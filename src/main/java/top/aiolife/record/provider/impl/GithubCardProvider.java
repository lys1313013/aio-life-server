package top.aiolife.record.provider.impl;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.vo.DashboardCardVO;
import top.aiolife.record.provider.CardUnavailableException;
import top.aiolife.record.provider.DashboardCardProvider;
import top.aiolife.record.service.CodingPlatformService;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.scheduling.service.ScheduledJobRules;

/**
 * GitHub 卡片提供者
 *
 * @author Lys
 * @date 2026/02/17
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GithubCardProvider implements DashboardCardProvider {

    private final IUserThirdPartyAccountService userThirdPartyAccountService;
    private final RedisUtil redisUtil;
    private final CodingPlatformService codingPlatform;

    /**
     * 按用户隔离卡片可见性，绑定变更时由 UserThirdPartyAccountServiceImpl 失效。
     */
    private static final String VISIBLE_KEY_PREFIX = "github:visible:";

    /**
     * 决策缓存时长。绑定变更时会被主动失效，此 TTL 仅作为兜底
     */
    private static final long VISIBLE_CACHE_MINUTES = 10;

    @Override
    public String getType() {
        return "GITHUB";
    }

    @Override
    public String getTitle() {
        return "GitHub";
    }

    @Override
    public String getTotalTitle() {
        return "连续提交";
    }

    @Override
    public int getOrder() {
        return 3;
    }

    @Override
    public boolean isVisible(long userId) {
        return isCardVisible(userId);
    }

    /**
     * 判断该用户是否展示 GitHub 卡片（绑定有效：有用户名 + 有 Token）。
     * 决策结果走 Redis 缓存，未命中回源数据库并回写，避免每次 /dashboard/tasks 都查库。
     *
     * @param userId 用户 ID
     * @return true 表示应展示
     */
    private boolean isCardVisible(long userId) {
        String key = VISIBLE_KEY_PREFIX + userId;
        String cached = redisUtil.get(key);
        if (cached != null) {
            return Boolean.parseBoolean(cached);
        }
        boolean visible = githubBinding(userId) != null;
        redisUtil.set(key, String.valueOf(visible), VISIBLE_CACHE_MINUTES, TimeUnit.MINUTES);
        return visible;
    }

    private UserThirdPartyAccountEntity githubBinding(long userId) {
        var bind = userThirdPartyAccountService.getBindByUserIdAndPlatform(userId, "github");
        return bind != null
                        && StringUtils.hasText(bind.getPlatformUsername())
                        && StringUtils.hasText(bind.getAccessToken())
                ? bind
                : null;
    }

    @Override
    public boolean isPendingToday(long userId) {
        var bind = githubBinding(userId);
        if (bind == null) {
            return false;
        }
        var status = contributions(bind);
        return status != null && Integer.valueOf(0).equals(status.todayCount());
    }

    @Override
    public DashboardCardVO getCard(long userId) {
        if (!isCardVisible(userId)) {
            return null;
        }
        var bind = githubBinding(userId);
        if (bind == null) {
            return null;
        }

        var card = new DashboardCardVO();
        card.setType(getType());
        card.setTitle(getTitle());
        card.setIconClickUrl("https://github.com/" + bind.getPlatformUsername());
        card.setTotalTitle(getTotalTitle());

        var status = contributions(bind);
        if (status == null) {
            throw new CardUnavailableException();
        }
        card.setTitleClickUrl(card.getIconClickUrl());
        card.setTotalValue(status.streak() + " 天");
        if (status.todayCount() == null) {
            card.setValue("待更新");
        } else {
            card.setValue(status.todayCount().toString());
            card.setValueColor(status.todayCount() > 0 ? DashboardCardColors.POSITIVE : DashboardCardColors.NEGATIVE);
        }
        return card;
    }

    /** 日历未返回今天的有效计数时保持未知，不能把昨天或缺失值当作今天的零贡献。 */
    private record Contributions(Integer todayCount, int streak) {}

    private Contributions contributions(UserThirdPartyAccountEntity bind) {
        JsonNode weeks;
        try {
            weeks = codingPlatform
                    .githubCalendarForBinding(bind)
                    .at("/data/user/contributionsCollection/contributionCalendar/weeks");
        } catch (IllegalStateException ex) {
            log.warn("GitHub 贡献日历查询失败，跳过本次状态判断");
            return null;
        }
        if (!weeks.isArray()) {
            return null;
        }

        Map<String, Integer> counts = new HashMap<>();
        for (var week : weeks) {
            var days = week.path("contributionDays");
            if (!days.isArray()) {
                return null;
            }
            for (var day : days) {
                var count = day.path("contributionCount");
                String date = day.path("date").stringValue(null);
                if (date != null && count.isIntegralNumber() && count.canConvertToInt() && count.intValue() >= 0) {
                    counts.put(date, count.intValue());
                }
            }
        }
        LocalDate today = LocalDate.now(ScheduledJobRules.ZONE);
        Integer todayCount = counts.get(today.toString());
        // 今日尚无贡献时保留截至昨天的连续天数，遇到中断或日期缺口即停止。
        int streak = todayCount != null && todayCount > 0 ? 1 : 0;
        for (var date = today.minusDays(1); counts.getOrDefault(date.toString(), 0) > 0; date = date.minusDays(1)) {
            streak++;
        }
        return new Contributions(todayCount, streak);
    }
}
