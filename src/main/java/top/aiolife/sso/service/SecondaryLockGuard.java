package top.aiolife.sso.service;

import cn.dev33.satoken.stp.StpUtil;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.sso.util.SecondaryLockSession;

/** 检查首页展示与现有业务 MCP 的解锁状态。 */
@Component
@RequiredArgsConstructor
public class SecondaryLockGuard {
    private final SecondaryLockMenuResolver menuResolver;
    private final RedisUtil redisUtil;

    public void checkMenus(long userId, String... menus) {
        checkCurrentSession(userId, menuResolver.findLockedMenus(userId, Set.of(menus)));
    }

    /** 聚合页一次加载整棵锁树，每个锁只校验一次。后台任务无交互会话，不复用用户解锁。 */
    public Map<String, String> blockedMenus(long userId, Set<String> menus, boolean interactive) {
        var locks = menuResolver.loadLockedPaths(userId);
        if (locks.isEmpty()) {
            return Map.of();
        }
        String session = interactive ? SecondaryLockSession.currentHash() : null;
        Map<String, Boolean> unlocked = new HashMap<>();
        Map<String, String> blocked = new HashMap<>();
        for (String path : menus) {
            for (String lock : menuResolver.findLockedMenus(locks, Set.of(path))) {
                if (!interactive
                        || !unlocked.computeIfAbsent(
                                lock, key -> SecondaryLockSession.isUnlocked(redisUtil, userId, session, key))) {
                    blocked.put(path, lock);
                    break;
                }
            }
        }
        return blocked;
    }

    /** 通用工具还要按最终业务路径检查锁，包含父菜单和路径与菜单相同的情况。 */
    public void checkRequest(String path) {
        long userId = StpUtil.getLoginIdAsLong();
        checkCurrentSession(userId, menuResolver.findMatchedPaths(userId, path));
    }

    public void checkTool(String name) {
        long userId = StpUtil.getLoginIdAsLong();
        checkCurrentSession(userId, menuResolver.findLockedMenus(userId, SecondaryLockPolicy.toolMenus(name)));
    }

    private void checkCurrentSession(long userId, Set<String> locks) {
        if (!locks.isEmpty()) {
            checkLocks(userId, SecondaryLockSession.currentHash(), locks);
        }
    }

    private void checkLocks(long userId, String sessionHash, Set<String> locks) {
        for (String path : locks) {
            if (!SecondaryLockSession.isUnlocked(redisUtil, userId, sessionHash, path)) {
                throw new SecondaryLockRequiredException(path);
            }
        }
    }
}
