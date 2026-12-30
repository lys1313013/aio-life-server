package top.aiolife.record.service.achievement;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.mapper.UserAchievementMapper;
import top.aiolife.record.pojo.entity.UserAchievementEntity;
import top.aiolife.record.service.ProgressMeasure;
import top.aiolife.scheduling.service.ScheduledJobRules;

/** 本地计算只访问数据库。每个外部平台按绑定独立限流、并行刷新，异步任务不依赖请求线程。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AchievementRefresh {
    private final List<AchievementSource> sources;
    private final AchievementAccount accounts;
    private final UserAchievementMapper mapper;
    private final RedisUtil redis;
    private final ExecutorService workers = new ThreadPoolExecutor(
            0,
            16,
            30,
            TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            Thread.ofPlatform().daemon().name("achievement-sync-", 0).factory());

    @PreDestroy
    void close() {
        workers.shutdownNow();
    }

    record Status(boolean refreshing, List<String> failedSources) {}

    /** 键中不含用户名或凭据。绑定切换后旧请求的状态不参与新账号的响应。 */
    private record Channel(long userId, String platform, String account) {
        String label() {
            return platform == null ? "local" : platform;
        }

        String key(String suffix) {
            return "achievement:" + userId + ":" + label() + ":" + Objects.toString(account, "") + ":" + suffix;
        }
    }

    private Map<String, Channel> channels(AchievementAccess.Scope scope) {
        Map<String, Channel> result = new LinkedHashMap<>();
        for (var badge : scope.catalog()) {
            String platform = badge.platform();
            if (result.containsKey(platform) || scope.lock(badge) != null) {
                continue;
            }
            String account = scope.account(platform);
            if (platform == null || account != null) {
                result.put(platform, new Channel(scope.userId(), platform, account));
            }
        }
        return result;
    }

    Status status(AchievementAccess.Scope scope) {
        var channels = channels(scope).values();
        var keys = new ArrayList<String>();
        for (var channel : channels) {
            keys.add(channel.key("running"));
            keys.add(channel.key("failed"));
        }
        var statuses = redis.multiGet(keys);
        int i = 0;
        boolean refreshing = false;
        var failures = new ArrayList<String>();
        for (var channel : channels) {
            if (statuses.get(i++) != null) {
                refreshing = true;
            }
            if (statuses.get(i++) != null) {
                failures.add(channel.label());
            }
        }
        return new Status(refreshing, failures);
    }

    /** 同账号本地计算同步完成，外部请求由轮询读取结果。调度器等待所有平台完成再推进游标。 */
    CompletableFuture<Boolean> start(AchievementAccess.Scope scope) {
        var tasks = new ArrayList<CompletableFuture<Boolean>>();
        var channels = channels(scope);
        var local = channels.get(null);
        if (local != null) {
            tasks.add(CompletableFuture.completedFuture(local(scope, local)));
        }
        for (var source : sources) {
            if (!(source instanceof ExternalAchievementSource external)) {
                continue;
            }
            var channel = channels.get(external.platform());
            if (channel != null) {
                tasks.add(remote(scope, channel, external));
            }
        }
        return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> tasks.stream().allMatch(CompletableFuture::join));
    }

    private boolean local(AchievementAccess.Scope scope, Channel channel) {
        var token = UUID.randomUUID().toString();
        if (!redis.setIfAbsent(channel.key("running"), token, 60, TimeUnit.SECONDS)) {
            return true;
        }
        try {
            boolean success = true;
            var now = LocalDateTime.now(ScheduledJobRules.ZONE);
            var values = new LinkedHashMap<String, AchievementProgress>();
            for (var source : sources) {
                if (source instanceof ExternalAchievementSource) {
                    continue;
                }
                String menu = source.requiredMenu();
                if (menu != null
                        && scope.catalog().stream()
                                .noneMatch(badge -> badge.menuPaths().contains(menu) && scope.lock(badge) == null)) {
                    continue;
                }
                try {
                    values.putAll(source.evaluate(scope.userId(), now.toLocalDate()));
                } catch (RuntimeException ex) {
                    success = false;
                    log.warn(
                            "成就来源 {} 暂不可用，异常类型 {}",
                            source.getClass().getSimpleName(),
                            ex.getClass().getSimpleName());
                }
            }
            save(scope, channel, values, now);
            return finish(channel, success);
        } finally {
            redis.unlock(channel.key("running"), token);
        }
    }

    private CompletableFuture<Boolean> remote(
            AchievementAccess.Scope scope, Channel channel, ExternalAchievementSource source) {
        String token = UUID.randomUUID().toString();
        if (redis.hasKey(channel.key("cooldown"))
                || !redis.setIfAbsent(channel.key("running"), token, 60, TimeUnit.SECONDS)) {
            return CompletableFuture.completedFuture(true);
        }
        var now = LocalDateTime.now(ScheduledJobRules.ZONE);
        try {
            return CompletableFuture.supplyAsync(() -> source.evaluate(scope.userId(), now.toLocalDate()), workers)
                    .orTimeout(30, TimeUnit.SECONDS)
                    .handle((values, error) -> {
                        try {
                            if (error != null) {
                                log.warn(
                                        "成就平台 {} 刷新失败，异常类型 {}",
                                        channel.label(),
                                        error.getClass().getSimpleName());
                                return finish(channel, false);
                            }
                            if (!channel.account()
                                    .equals(accounts.keys(scope.userId()).get(channel.platform()))) {
                                return true;
                            }
                            save(scope, channel, values, now);
                            return finish(channel, true);
                        } catch (RuntimeException ex) {
                            log.warn(
                                    "成就平台 {} 保存失败，异常类型 {}",
                                    channel.label(),
                                    ex.getClass().getSimpleName());
                            return finish(channel, false);
                        } finally {
                            redis.unlock(channel.key("running"), token);
                        }
                    });
        } catch (RejectedExecutionException busy) {
            try {
                return CompletableFuture.completedFuture(finish(channel, false));
            } finally {
                redis.unlock(channel.key("running"), token);
            }
        }
    }

    private boolean finish(Channel channel, boolean success) {
        if (success) {
            redis.delete(channel.key("failed"));
        } else {
            redis.set(channel.key("failed"), "1", 1, TimeUnit.DAYS);
        }
        if (channel.platform() != null) {
            redis.set(channel.key("cooldown"), "1", success ? 300 : 15, TimeUnit.SECONDS);
        }
        return success;
    }

    /** 当前范围内有证据才写入。缺失数据不清空旧进度，授权来源交集外的结果不落库。 */
    private void save(
            AchievementAccess.Scope scope,
            Channel channel,
            Map<String, AchievementProgress> values,
            LocalDateTime checkedAt) {
        var rows = new ArrayList<UserAchievementEntity>();
        for (var badge : scope.catalog()) {
            if (!Objects.equals(badge.platform(), channel.platform()) || scope.lock(badge) != null) {
                continue;
            }
            var progress = values.get(badge.code());
            if (progress == null) {
                continue;
            }
            var row = new UserAchievementEntity();
            row.setId(IdWorker.getId());
            row.setUserId(scope.userId());
            row.setBadgeCode(badge.code());
            row.setAccountKey(channel.account());
            row.setProgress(progress.current());
            row.setCheckedAt(checkedAt);
            row.setTrackingSince(progress.trackingSince());
            if (ProgressMeasure.atLeast(progress.current(), badge.target()).achieved()) {
                row.setUnlockedAt(checkedAt);
                row.setReachedOn(progress.reachedOn());
            }
            rows.add(row);
        }
        if (!rows.isEmpty()) {
            mapper.upsertBatch(rows);
        }
    }
}
