package top.aiolife.record.service.achievement;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.client.DuolingoClient;
import top.aiolife.record.client.ShanbayOpenApiClient;
import top.aiolife.record.mapper.AchievementDayMapper;
import top.aiolife.record.pojo.entity.AchievementDayEntity;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.record.service.IWereadService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LearningAchievementSourceTest {
    private static final JsonMapper JSON =
            JsonMapper.builderWithJackson2Defaults().build();

    private static final LocalDate TODAY = LocalDate.of(2026, 1, 4);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long USER = 99L;
    private final IUserThirdPartyAccountService accounts = mock(IUserThirdPartyAccountService.class);
    private final IWereadService weread = mock(IWereadService.class);
    private final AchievementDayMapper evidence = mock(AchievementDayMapper.class);
    private final DuolingoClient duo = mock(DuolingoClient.class);
    private final ShanbayOpenApiClient shanbay = mock(ShanbayOpenApiClient.class);
    private final RedisUtil redis = mock(RedisUtil.class);
    private final WereadAchievementSource books = new WereadAchievementSource(weread);
    private final DuolingoAchievementSource language = new DuolingoAchievementSource(accounts, duo, evidence);
    private final ShanbayAchievementSource words = new ShanbayAchievementSource(
            accounts,
            shanbay,
            evidence,
            redis,
            Clock.fixed(TODAY.atTime(23, 45).atZone(ZONE).toInstant(), ZONE));

    private UserThirdPartyAccountEntity bind(String platform) {
        var binding = UserThirdPartyAccountEntity.builder()
                .userId(USER)
                .platform(platform)
                .platformUsername("reader")
                .accessToken("test-token")
                .build();
        when(accounts.getBindByUserIdAndPlatform(USER, platform)).thenReturn(binding);
        return binding;
    }

    @Test
    void evaluate_未绑定不请求也不推断零值() {
        assertTrue(books.evaluate(USER, TODAY).isEmpty());
        assertTrue(language.evaluate(USER, TODAY).isEmpty());
        assertTrue(words.evaluate(USER, TODAY).isEmpty());
        verify(weread, never()).highlightCountForUser(USER);
        verifyNoInteractions(duo, shanbay, redis, evidence);
    }

    @Test
    void weread_总计秒数向下取整且不重复叠加明细() throws Exception {
        when(weread.statsForUser(USER, "overall", 0L)).thenReturn(JSON.readTree("""
                {"totalReadTime":3599,"readDays":365,"readTimes":{"1735689600":3599}}
                """));
        when(weread.highlightCountForUser(USER)).thenReturn(5000);
        var result = books.evaluate(USER, TODAY);
        assertEquals(18, result.size());
        assertEquals(new AchievementProgress(59, null), result.get("105"));
        assertEquals(new AchievementProgress(5000, null), result.get("116"));
        assertEquals(new AchievementProgress(365, null), result.get("120"));
    }

    @Test
    void weread_缺失天数且笔记本分页失败时保留可靠时长() throws Exception {
        when(weread.statsForUser(USER, "overall", 0L)).thenReturn(JSON.readTree("""
                {"totalReadTime":3600,"readDays":-1}
                """));
        when(weread.highlightCountForUser(USER)).thenThrow(new IllegalStateException());
        var result = books.evaluate(USER, TODAY);
        assertEquals(6, result.size());
        assertEquals(60, result.get("105").current());
        assertFalse(result.containsKey("111"));
        assertFalse(result.containsKey("117"));
    }

    private static AchievementDayEntity observed(LocalDate day, int streak) {
        var row = new AchievementDayEntity();
        row.setActivityDate(day);
        row.setActivityCount(streak);
        return row;
    }

    @Test
    void duolingo_首次同步长连胜只计有证据的结束日且不回推保护日() {
        String key = AchievementAccount.key(bind("duolingo"));
        when(duo.getStreak("reader")).thenReturn(Optional.of(new DuolingoClient.Streak(365, TODAY)));
        when(evidence.listCounts(USER, "duolingo", key)).thenReturn(List.of(observed(TODAY, 365)));
        var result = language.evaluate(USER, TODAY);
        verify(evidence).recordCounts(USER, "duolingo", key, Map.of(TODAY, 365));
        assertEquals(14, result.size());
        assertEquals(new AchievementProgress(365, TODAY), result.get("127"));
        assertNull(result.get("123").reachedOn());
        assertEquals(new AchievementProgress(1, TODAY, TODAY), result.get("130"));
        assertEquals(new AchievementProgress(1, null, TODAY), result.get("131"));
    }

    @Test
    void duolingo_已有证据保留历史最佳且缺失日期不补学习日() {
        String key = AchievementAccount.key(bind("duolingo"));
        when(duo.getStreak("reader")).thenReturn(Optional.of(new DuolingoClient.Streak(1, null)));
        when(evidence.listCounts(USER, "duolingo", key)).thenReturn(List.of(observed(TODAY.minusDays(5), 30)));
        var result = language.evaluate(USER, TODAY);
        assertEquals(new AchievementProgress(30, TODAY.minusDays(5)), result.get("124"));
        assertEquals(1, result.get("130").current());
    }

    @Test
    void duolingo_未来日期不得生成证据() {
        bind("duolingo");
        when(duo.getStreak("reader")).thenReturn(Optional.of(new DuolingoClient.Streak(123, TODAY.plusDays(1))));
        assertThrows(IllegalStateException.class, () -> language.evaluate(USER, TODAY));
        verifyNoInteractions(evidence);
    }

    @Test
    void shanbay_只计算已确认日期且不主动创建任务() {
        String key = AchievementAccount.key(bind("shanbay"));
        var start = TODAY.minusDays(8);
        var days = start.datesUntil(start.plusDays(7)).toList();
        when(evidence.listDays(USER, "shanbay", key))
                .thenReturn(List.of(
                        days.getFirst(),
                        days.get(1),
                        days.get(2),
                        days.get(3),
                        days.get(4),
                        days.get(5),
                        days.get(6),
                        TODAY,
                        TODAY.plusDays(1)));
        var result = words.evaluate(USER, TODAY);
        verifyNoInteractions(shanbay);
        assertEquals(14, result.size());
        assertEquals(new AchievementProgress(7, TODAY.minusDays(2), start), result.get("137"));
        assertEquals(new AchievementProgress(8, start, start), result.get("144"));
        assertNull(result.get("145").reachedOn());
    }

    @Test
    void shanbay_首页已有任务可后台复查并记录当天() {
        var binding = bind("shanbay");
        String key = AchievementAccount.key(binding);
        String task = "achievement:shanbay:task:" + USER + ":" + key + ":" + TODAY;
        words.observe(USER, binding, "demo", TODAY, false);
        verify(redis).set(task, "demo", 1, TimeUnit.DAYS);
        when(redis.get(task)).thenReturn("demo");
        when(shanbay.currentBookId("test-token")).thenReturn(Optional.of("demo"));
        when(shanbay.todayProgress("test-token", "demo"))
                .thenReturn(Optional.of(new ShanbayOpenApiClient.LearningProgress(33, true)));
        when(evidence.listDays(USER, "shanbay", key)).thenReturn(List.of(TODAY));
        var result = words.evaluate(USER, TODAY);
        verify(evidence).recordDays(USER, "shanbay", key, List.of(TODAY));
        verify(redis).delete(task);
        assertEquals(1, result.get("144").current());
    }

    @Test
    void shanbay_已换词书不触发新词书任务() {
        bind("shanbay");
        when(redis.get(anyString())).thenReturn("old");
        when(shanbay.currentBookId("test-token")).thenReturn(Optional.of("new"));
        assertTrue(words.evaluate(USER, TODAY).isEmpty());
        verify(shanbay, never()).todayProgress(anyString(), anyString());
    }

    @Test
    void shanbay_首页已完成立即记录且跨日请求不误记() {
        var binding = bind("shanbay");
        words.observe(USER, binding, "demo", TODAY.minusDays(1), true);
        verifyNoInteractions(evidence);
        words.observe(USER, binding, "demo", TODAY, true);
        verify(evidence).recordDays(USER, "shanbay", AchievementAccount.key(binding), List.of(TODAY));
        verifyNoInteractions(shanbay);
    }
}
