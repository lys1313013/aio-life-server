package top.aiolife.record.provider.impl;

import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import top.aiolife.record.client.ShanbayOpenApiClient;
import top.aiolife.record.pojo.vo.DashboardCardVO;
import top.aiolife.record.provider.DashboardCardProvider;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.record.service.achievement.ShanbayAchievementSource;

/** 扇贝当前词书的今日学习概览。 */
@Component
@RequiredArgsConstructor
public class ShanbayCardProvider implements DashboardCardProvider {
    private static final String BOOKS_URL = "https://web.shanbay.com/wordsweb/#/books";
    private static final int TASK_PENDING_REFRESH_SECONDS = 15;

    private final IUserThirdPartyAccountService accounts;
    private final ShanbayOpenApiClient client;
    private final ShanbayAchievementSource achievements;

    @Override
    public String getType() {
        return "SHANBAY";
    }

    @Override
    public String getTitle() {
        return "扇贝单词";
    }

    @Override
    public String getTotalTitle() {
        return "今日时长";
    }

    @Override
    public int getOrder() {
        return 5;
    }

    @Override
    public boolean isVisible(long userId) {
        return StringUtils.hasText(boundKey(userId));
    }

    @Override
    public boolean isPendingToday(long userId) {
        var key = boundKey(userId);
        return StringUtils.hasText(key)
                && client.currentBookId(key)
                        .flatMap(book -> client.todayProgress(key, book))
                        .map(progress -> !progress.finished())
                        .orElse(false);
    }

    @Override
    public DashboardCardVO getCard(long userId) {
        var binding = accounts.getBindByUserIdAndPlatform(userId, "shanbay");
        String apiKey = binding == null ? null : binding.getAccessToken();
        if (!StringUtils.hasText(apiKey)) {
            return null;
        }
        String bookId = client.currentBookId(apiKey).orElse(null);
        String booksUrl = bookId == null ? BOOKS_URL : BOOKS_URL + "/setting/" + bookId;
        var card = new DashboardCardVO();
        card.setType(getType());
        card.setTitle(getTitle());
        card.setIconClickUrl(booksUrl);
        card.setTitleClickUrl(booksUrl);
        card.setTotalTitle(getTotalTitle());
        card.setTotalValue("—");
        card.setValueColor("");
        if (bookId == null) {
            card.setValue("未选词书");
            return card;
        }
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        var progress = client.todayProgress(apiKey, bookId).orElse(null);
        if (progress == null) {
            card.setValue("准备中");
            card.setRefreshInterval(TASK_PENDING_REFRESH_SECONDS);
            return card;
        }
        boolean checkedIn = progress.finished();
        achievements.observe(userId, binding, bookId, day, checkedIn);
        card.setValue(checkedIn ? "已打卡" : "未打卡");
        card.setValueColor(checkedIn ? DashboardCardColors.POSITIVE : DashboardCardColors.NEGATIVE);
        long minutes = checkedIn ? Math.round(progress.learningSeconds() / 60.0) : 0;
        card.setTotalValue(minutes + " 分钟");
        return card;
    }

    private String boundKey(long userId) {
        var binding = accounts.getBindByUserIdAndPlatform(userId, "shanbay");
        return binding == null ? null : binding.getAccessToken();
    }
}
