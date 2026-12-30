package top.aiolife.record.provider.impl;

import com.alibaba.fastjson2.JSONObject;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.client.DuolingoClient;
import top.aiolife.record.client.ShanbayOpenApiClient;
import top.aiolife.record.client.WeReadClient;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.IExerciseRecordService;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.record.service.achievement.ShanbayAchievementSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CardReminderStatusTest {
    private final IUserThirdPartyAccountService accounts = mock(IUserThirdPartyAccountService.class);

    @Test
    void 阅读按连续阅读的有效分钟判断且缺少统计不提醒() {
        var client = mock(WeReadClient.class);
        var provider = new ReadCardProvider(accounts, client, mock(RedisUtil.class));
        when(accounts.getBindByUserIdAndPlatform(7L, "weread"))
                .thenReturn(UserThirdPartyAccountEntity.builder()
                        .accessToken("fixture")
                        .build());
        var data = new JSONObject();
        when(client.getCurrentMonthReadData("fixture")).thenReturn(data);
        assertFalse(provider.isPendingToday(7L));
        var times = new JSONObject();
        data.put("readTimes", times);
        var zone = ZoneId.of("Asia/Shanghai");
        String today = String.valueOf(LocalDate.now(zone).atStartOfDay(zone).toEpochSecond());
        times.put(today, 59);
        assertTrue(provider.isPendingToday(7L));
        times.put(today, 60);
        assertFalse(provider.isPendingToday(7L));
    }

    @Test
    void 扇贝未选词书和任务准备中均跳过() {
        var client = mock(ShanbayOpenApiClient.class);
        var provider = new ShanbayCardProvider(accounts, client, mock(ShanbayAchievementSource.class));
        when(accounts.getBindByUserIdAndPlatform(7L, "shanbay"))
                .thenReturn(UserThirdPartyAccountEntity.builder()
                        .accessToken("fixture")
                        .build());
        assertFalse(provider.isPendingToday(7L));
        when(client.currentBookId("fixture")).thenReturn(Optional.of("book"));
        assertFalse(provider.isPendingToday(7L));
        when(client.todayProgress("fixture", "book"))
                .thenReturn(Optional.of(new ShanbayOpenApiClient.LearningProgress(120, false)))
                .thenReturn(Optional.of(new ShanbayOpenApiClient.LearningProgress(120, true)));
        assertTrue(provider.isPendingToday(7L));
        assertFalse(provider.isPendingToday(7L));
    }

    @Test
    void 多邻国状态未知不提醒且运动按当天记录判断() {
        var client = mock(DuolingoClient.class);
        var provider = new DuolingoCardProvider(accounts, client);
        when(accounts.getBindByUserIdAndPlatform(7L, "duolingo"))
                .thenReturn(UserThirdPartyAccountEntity.builder()
                        .platformUsername("fixture")
                        .build());
        when(client.getStreak("fixture"))
                .thenReturn(Optional.of(new DuolingoClient.Streak(3, null)))
                .thenReturn(Optional.of(new DuolingoClient.Streak(0, null)));
        assertFalse(provider.isPendingToday(7L));
        assertTrue(provider.isPendingToday(7L));
        var records = mock(IExerciseRecordService.class);
        when(records.countTodayExerciseTypes(7L)).thenReturn(0, 1);
        var exercise = new ExerciseCardProvider(records);
        assertTrue(exercise.isPendingToday(7L));
        assertFalse(exercise.isPendingToday(7L));
    }
}
