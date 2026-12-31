package top.aiolife.sso.service;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.entity.UserSecondaryLockMenuEntity;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.pojo.entity.SysMenuEntity;
import top.aiolife.system.service.MenuAccessReader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SecondaryLockMenuResolverTest {
    @Test
    void 公共分类增删改查和排序继承系统管理锁且不锁个人字典数据() {
        var locks = mock(UserSecondaryLockMenuMapper.class);
        var menus = mock(ISysMenuMapper.class);
        var lock = new UserSecondaryLockMenuEntity();
        lock.setMenuId(1900L);
        when(locks.selectForAccessControl(anyLong())).thenReturn(List.of(lock));
        var system = new SysMenuEntity();
        system.setId(1900L);
        system.setPath("/system");
        when(menus.selectAllForAccessControl()).thenReturn(List.of(system));
        var resolver = new SecondaryLockMenuResolver(locks, new MenuAccessReader(menus));
        for (String suffix : List.of("", "/query", "/42", "/reSort")) {
            assertEquals(Set.of("/system"), resolver.findMatchedPaths(1L, "/userDictData/admin" + suffix));
        }
        assertEquals(Set.of("/system"), resolver.findMatchedPaths(1L, "/userDictType/dictTypeEnum"));
        assertEquals(Set.of("/system"), resolver.findMatchedPaths(1L, "/system/membership-providers"));
        assertEquals(Set.of("/system"), resolver.findMatchedPaths(1L, "/system/membership-providers/42"));
        assertEquals(Set.of(), resolver.findMatchedPaths(1L, "/membership/providers"));
        assertEquals(Set.of(), resolver.findMatchedPaths(1L, "/userDictData/query"));
    }

    @Test
    void 新配置无需提交后Redis失效即可被其它实例读取() {
        var locks = mock(UserSecondaryLockMenuMapper.class);
        var menus = mock(ISysMenuMapper.class);
        var row = new UserSecondaryLockMenuEntity();
        row.setMenuId(7L);
        when(locks.selectForAccessControl(anyLong()))
                .thenReturn(List.of())
                .thenReturn(List.of(row))
                .thenReturn(List.of());
        var first = new SecondaryLockMenuResolver(locks, new MenuAccessReader(menus));
        var restarted = new SecondaryLockMenuResolver(locks, new MenuAccessReader(menus));
        assertEquals(List.of(), first.getLockedMenuIds(1));
        // 模拟数据库提交后进程直接退出，没有任何回调、Redis版本更新或缓存清理。
        assertEquals(List.of(7L), restarted.getLockedMenuIds(1));
        assertEquals(List.of(), first.getLockedMenuIds(1));
        verify(locks, times(3)).selectForAccessControl(1);
    }

    @Test
    void 菜单路径变化立即改变保护范围且数据库失败不会使用旧授权() {
        var locks = mock(UserSecondaryLockMenuMapper.class);
        var menus = mock(ISysMenuMapper.class);
        var row = new UserSecondaryLockMenuEntity();
        row.setMenuId(7L);
        when(locks.selectForAccessControl(anyLong())).thenReturn(List.of(row));
        var old = new SysMenuEntity();
        old.setId(7L);
        old.setPath("/old");
        var changed = new SysMenuEntity();
        changed.setId(7L);
        changed.setPath("/new");
        when(menus.selectAllForAccessControl())
                .thenReturn(List.of(old))
                .thenReturn(List.of(changed))
                .thenThrow(new IllegalStateException("database unavailable"));
        var guard = new SecondaryLockMenuResolver(locks, new MenuAccessReader(menus));
        assertEquals(Set.of("/old"), guard.getLockedPaths(1));
        assertEquals(Set.of("/new"), guard.getLockedPaths(1));
        assertThrows(IllegalStateException.class, () -> guard.getLockedPaths(1));
    }
}
