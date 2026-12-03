package top.aiolife.sso.service;

import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.sso.util.SecondaryLockSession;

import java.util.Set;

/** 检查首页展示与现有业务 MCP 的解锁状态。 */
@Component
@RequiredArgsConstructor
public class SecondaryLockGuard {
    private final SecondaryLockMenuResolver menuResolver;
    private final RedisUtil redisUtil;

    public void checkMenus(long userId, String... menus) {
        checkCurrentSession(userId, menuResolver.findLockedMenus(userId, Set.of(menus)));
    }

    public void checkTool(String name) {
        long userId = StpUtil.getLoginIdAsLong();
        checkCurrentSession(userId, menuResolver.findLockedMenus(userId, SecondaryLockPolicy.toolMenus(name)));
    }

    private void checkCurrentSession(long userId, Set<String> locks) {
        if (!locks.isEmpty()) checkLocks(userId, SecondaryLockSession.currentHash(), locks);
    }

    private void checkLocks(long userId, String sessionHash, Set<String> locks) {
        for (String path : locks) {
            if (!SecondaryLockSession.isUnlocked(redisUtil, userId, sessionHash, path)) {
                throw new SecondaryLockRequiredException(path);
            }
        }
    }
}
