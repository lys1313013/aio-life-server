package top.aiolife.record.service.achievement;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.record.mapper.UserAchievementMapper;

/** 逐账号、游标分批执行。定时任务不使用任何交互会话，不解锁受保护的来源。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AchievementJob {
    private final UserAchievementMapper mapper;
    private final AchievementAccess access;
    private final AchievementRefresh refresh;

    public void refreshAll() {
        long after = Long.MIN_VALUE;
        int failures = 0;
        while (true) {
            var ids = mapper.scanUserIds(after, 100);
            if (ids.isEmpty()) {
                break;
            }
            for (long userId : ids) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new IllegalStateException("成就回算中断");
                }
                try {
                    var scope = access.resolve(userId, false);
                    if (scope != null && !refresh.start(scope).join()) {
                        failures++;
                    }
                } catch (RuntimeException ex) {
                    failures++;
                    log.warn("成就回算异常，账号 {}，异常类型 {}", userId, ex.getClass().getSimpleName());
                }
            }
            after = ids.getLast();
        }
        if (failures > 0) {
            throw new IllegalStateException("部分成就回算失败，账号数 " + failures);
        }
    }
}
