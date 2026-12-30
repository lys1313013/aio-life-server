package top.aiolife.record.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.client.LeetcodeClient;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.leetcode.RecentACSubmissionsResponse;
import top.aiolife.record.pojo.leetcode.TodayRecordResponse;
import top.aiolife.record.pojo.leetcode.UserCalendarResponse;
import top.aiolife.record.service.ILeetcodeService;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.sso.pojo.entity.UserEntity;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/10 00:06
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeetcodeServiceImpl implements ILeetcodeService {

    private final IUserThirdPartyAccountService userThirdPartyAccountService;

    private final RedisUtil redisUtil;

    private final LeetcodeClient leetcodeClient;

    private final ObjectMapper objectMapper;

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 每日一题确定后按上海日期固定。用户提交状态只查共享数据。 */
    private final Cache<LocalDate, String> dailyQuestions = Caffeine.newBuilder()
            .maximumSize(2)
            .expireAfterWrite(1, TimeUnit.DAYS)
            .build();

    @Override
    public Pair<Boolean, String> checkToday(UserEntity userEntity) {
        // 查询每日一题
        long start = System.currentTimeMillis();
        String todayTitleSlug = getTodayQuestionTitleSlug();
        long end = System.currentTimeMillis();
        log.info("查询每日一题耗时: {} ms", end - start);
        String todayUrl = "https://leetcode.cn/problems/" + todayTitleSlug + "/";

        // Redis 缓存逻辑
        String redisKey = "leetcode:daily-ac:" + LocalDate.now(ZONE) + ":" + userEntity.getId();
        if (redisUtil.hasKey(redisKey)) {
            return Pair.of(true, todayUrl);
        }

        UserThirdPartyAccountEntity bind =
                userThirdPartyAccountService.getBindByUserIdAndPlatform((long) userEntity.getId(), "leetcode");
        if (bind == null || bind.getPlatformUsername() == null) {
            throw new IllegalStateException("力扣账号已解绑");
        }
        String leetcodeAcct = bind.getPlatformUsername();

        // 查询最近提交
        RecentACSubmissionsResponse recentACSubmissions = leetcodeClient.fetchRecentAcSubmissions(leetcodeAcct);
        List<RecentACSubmissionsResponse.RecentACSubmission> submissions =
                recentACSubmissions.getData().getRecentACSubmissions();

        // 比对是否完成每日一题
        if (submissions == null) {
            throw new IllegalStateException("无法获取力扣提交记录");
        }
        LocalDate today = LocalDate.now(ZONE);
        for (var submission : submissions) {
            if (!todayTitleSlug.equals(submission.getQuestion().getTitleSlug())) {
                continue;
            }
            if (submission.getSubmitTime() == null) {
                throw new IllegalStateException("力扣提交时间缺失");
            }
            if (today.equals(Instant.ofEpochSecond(submission.getSubmitTime())
                    .atZone(ZONE)
                    .toLocalDate())) {
                redisUtil.set(redisKey, "1", 24, TimeUnit.HOURS);
                return Pair.of(true, todayUrl);
            }
        }
        return Pair.of(false, todayUrl);
    }

    @Override
    public Integer getTodaySubmissionCount(String leetcodeAcct) {
        if (leetcodeAcct == null || leetcodeAcct.isEmpty()) {
            return 0;
        }
        UserCalendarResponse userCalendar = leetcodeClient.getUserCalendar(leetcodeAcct);
        if (userCalendar == null
                || userCalendar.getData() == null
                || userCalendar.getData().getUserCalendar() == null) {
            return 0;
        }
        String submissionCalendar = userCalendar.getData().getUserCalendar().getSubmissionCalendar();
        if (submissionCalendar == null || submissionCalendar.isEmpty()) {
            return 0;
        }

        try {
            Map<String, Integer> calendarMap =
                    objectMapper.readValue(submissionCalendar, new TypeReference<Map<String, Integer>>() {});

            // 获取今天的 0 点时间戳（秒），LeetCode 使用的是 UTC 时间戳
            long todayStartTimestamp =
                    LocalDate.now(ZONE).atStartOfDay(ZoneOffset.UTC).toEpochSecond();

            return calendarMap.getOrDefault(String.valueOf(todayStartTimestamp), 0);
        } catch (Exception e) {
            log.error("解析 LeetCode 提交日历失败", e);
            return 0;
        }
    }

    /**
     * 获取每日一题的题目 slug
     */
    public String getTodayQuestionTitleSlug() {
        return dailyQuestions.get(LocalDate.now(ZONE), day -> {
            String key = "leetcode:cache:leetcode:today_title_slug:" + day;
            String slug = redisUtil.getObject(key, String.class);
            if (slug != null && !slug.isBlank()) {
                return slug;
            }
            TodayRecordResponse today = leetcodeClient.getTodayRecord();
            slug = today.getData().getTodayRecord().getFirst().getQuestion().getTitleSlug();
            if (slug == null || slug.isBlank()) {
                throw new IllegalStateException("力扣每日一题标识缺失");
            }
            redisUtil.setObject(key, slug, 24, TimeUnit.HOURS);
            return slug;
        });
    }
}
