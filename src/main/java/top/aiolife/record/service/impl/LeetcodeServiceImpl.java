package top.aiolife.record.service.impl;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import top.aiolife.record.client.LeetcodeClient;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.leetcode.RecentACSubmissionsResponse;
import top.aiolife.record.pojo.leetcode.TodayRecordResponse;
import top.aiolife.record.pojo.leetcode.UserCalendarResponse;
import top.aiolife.record.service.ILeetcodeService;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.sso.pojo.entity.UserEntity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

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

    private final CacheManager cacheManager;

    private final ObjectMapper objectMapper;

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private Cache localCache;

    @PostConstruct
    public void init() {
        this.localCache = cacheManager.getCache("leetcode");
    }

    /**
     * 多级缓存通用获取方法
     *
     * @param cacheKey 缓存键
     * @param clazz    返回类型
     * @param supplier 真正获取数据的方法
     * @param <T>      泛型
     * @return 数据
     */
    private <T> T getWithCache(String cacheKey, Class<T> clazz, Supplier<T> supplier) {
        // 1. 查询本地缓存
        T cached = localCache.get(cacheKey, clazz);
        if (cached != null) {
            log.info("多级缓存：命中本地缓存 key={}", cacheKey);
            return cached;
        }

        // 2. 查询 Redis 缓存
        String redisKey = "leetcode:cache:" + cacheKey;
        cached = redisUtil.getObject(redisKey, clazz);
        if (cached != null) {
            log.info("多级缓存：命中 Redis 缓存 key={}", redisKey);
            // 回写本地缓存
            localCache.put(cacheKey, cached);
            return cached;
        }

        // 3. 查询接口/数据库
        T result = supplier.get();
        if (result != null) {
            log.info("多级缓存：查询原始数据并回写缓存 key={}", cacheKey);
            // 回写 Redis 缓存（24小时过期）
            redisUtil.setObject(redisKey, result, 24, TimeUnit.HOURS);
            // 回写本地缓存
            localCache.put(cacheKey, result);
        }
        return result;
    }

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

        UserThirdPartyAccountEntity bind = userThirdPartyAccountService.getBindByUserIdAndPlatform((long) userEntity.getId(), "leetcode");
        if (bind == null || bind.getPlatformUsername() == null) {
            throw new IllegalStateException("力扣账号已解绑");
        }
        String leetcodeAcct = bind.getPlatformUsername();

        // 查询最近提交
        RecentACSubmissionsResponse recentACSubmissions = leetcodeClient.fetchRecentAcSubmissions(leetcodeAcct);
        List<RecentACSubmissionsResponse.RecentACSubmission> submissions = recentACSubmissions.getData().getRecentACSubmissions();

        // 比对是否完成每日一题
        if (submissions == null) throw new IllegalStateException("无法获取力扣提交记录");
        LocalDate today = LocalDate.now(ZONE);
        for (var submission : submissions) {
            if (!todayTitleSlug.equals(submission.getQuestion().getTitleSlug())) continue;
            if (submission.getSubmitTime() == null) throw new IllegalStateException("力扣提交时间缺失");
            if (today.equals(Instant.ofEpochSecond(submission.getSubmitTime()).atZone(ZONE).toLocalDate())) {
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
        if (userCalendar == null || userCalendar.getData() == null || userCalendar.getData().getUserCalendar() == null) {
            return 0;
        }
        String submissionCalendar = userCalendar.getData().getUserCalendar().getSubmissionCalendar();
        if (submissionCalendar == null || submissionCalendar.isEmpty()) {
            return 0;
        }

        try {
            Map<String, Integer> calendarMap = objectMapper.readValue(submissionCalendar, new TypeReference<Map<String, Integer>>() {
            });

            // 获取今天的 0 点时间戳（秒），LeetCode 使用的是 UTC 时间戳
            long todayStartTimestamp = LocalDate.now(ZONE).atStartOfDay(ZoneOffset.UTC).toEpochSecond();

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
        String cacheKey = "leetcode:today_title_slug:" + LocalDate.now(ZONE);
        return getWithCache(cacheKey, String.class, () -> {
            TodayRecordResponse todayRecord = leetcodeClient.getTodayRecord();
            return todayRecord.getData().getTodayRecord().get(0).getQuestion().getTitleSlug();
        });
    }
}
