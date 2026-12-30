package top.aiolife.system.service;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.aiolife.config.JsonConfig;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.mapper.IUserQuickNavMapper;
import top.aiolife.system.pojo.entity.SysMenuEntity;
import top.aiolife.system.pojo.entity.UserQuickNavEntity;
import top.aiolife.system.pojo.req.QuickNavSaveReq;
import top.aiolife.system.service.impl.QuickNavServiceImpl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class QuickNavClientStatusTest {
    @Test
    void 缺少列表或提交空值不可删除快捷导航() throws Exception {
        var rows = mock(IUserQuickNavMapper.class);
        var json = JsonConfig.apiMapper();
        var service = new QuickNavServiceImpl(rows, mock(ISysMenuMapper.class), mock(IMenuService.class), json);
        for (String input : List.of("{}", "{\"items\":null}", "{\"items\":[null]}")) {
            var req = json.readValue(input, QuickNavSaveReq.class);
            assertThrows(IllegalArgumentException.class, () -> service.saveMy(7L, List.of("user"), req));
        }
        verifyNoInteractions(rows);
    }

    @Test
    void 快捷导航最多保存十五项() {
        var rows = mock(IUserQuickNavMapper.class);
        var menus = mock(ISysMenuMapper.class);
        var access = mock(IMenuService.class);
        var service = new QuickNavServiceImpl(rows, menus, access, JsonConfig.apiMapper());
        when(access.getAccessibleMenuIds(7L, List.of("user"), MenuClient.MOBILE))
                .thenReturn(IntStream.rangeClosed(1, 16)
                        .mapToObj(i -> (long) i)
                        .collect(java.util.stream.Collectors.toSet()));
        var req = new QuickNavSaveReq();
        req.setItems(IntStream.rangeClosed(1, 15)
                .mapToObj(i -> {
                    var item = new QuickNavSaveReq.Item();
                    item.setMenuId((long) i);
                    item.setSortOrder(i - 1);
                    item.setIsEnabled(1);
                    return item;
                })
                .toList());
        assertDoesNotThrow(() -> service.saveMy(7L, List.of("user"), req, MenuClient.MOBILE));
        verify(rows).physicalDeleteByUserId(7L);
        verify(rows, never()).delete(any());
        verify(rows, times(15)).insert(any(UserQuickNavEntity.class));
        var extra = new QuickNavSaveReq.Item();
        extra.setMenuId(16L);
        extra.setSortOrder(15);
        extra.setIsEnabled(1);
        req.setItems(java.util.stream.Stream.concat(req.getItems().stream(), java.util.stream.Stream.of(extra))
                .toList());
        assertThrows(IllegalArgumentException.class, () -> service.saveMy(7L, List.of("user"), req, MenuClient.MOBILE));
    }

    @Test
    void 读取按端过滤且移动端保存不丢Web独有配置() {
        var rows = mock(IUserQuickNavMapper.class);
        var menus = mock(ISysMenuMapper.class);
        var access = mock(IMenuService.class);
        var service = new QuickNavServiceImpl(rows, menus, access, JsonConfig.apiMapper());
        var webRow = new UserQuickNavEntity();
        webRow.setMenuId(1L);
        webRow.setIsEnabled(1);
        webRow.setSortOrder(0);
        var mobileRow = new UserQuickNavEntity();
        mobileRow.setMenuId(2L);
        mobileRow.setIsEnabled(1);
        mobileRow.setSortOrder(1);
        when(rows.selectList(any())).thenReturn(List.of(webRow, mobileRow));
        var webMenu = new SysMenuEntity();
        webMenu.setId(1L);
        webMenu.setPath("/web");
        var mobileMenu = new SysMenuEntity();
        mobileMenu.setId(2L);
        mobileMenu.setPath("/mobile");
        when(menus.selectList(any())).thenReturn(List.of(webMenu, mobileMenu));
        when(access.getAccessibleMenuIds(7L, List.of("user"), MenuClient.WEB)).thenReturn(Set.of(1L));
        when(access.getAccessibleMenuIds(7L, List.of("user"), MenuClient.MOBILE))
                .thenReturn(Set.of(2L));
        assertEquals(
                List.of(1L),
                service.listMy(7L, List.of("user"), MenuClient.WEB).stream()
                        .map(m -> m.getMenuId())
                        .toList());
        assertEquals(
                List.of(2L),
                service.listMy(7L, List.of("user"), MenuClient.MOBILE).stream()
                        .map(m -> m.getMenuId())
                        .toList());
        var req = new QuickNavSaveReq();
        req.setItems(List.of());
        service.saveMy(7L, List.of("user"), req, MenuClient.MOBILE);
        verify(rows).physicalDeleteByUserId(7L);
        verify(rows, never()).delete(any());
        var inserted = ArgumentCaptor.forClass(UserQuickNavEntity.class);
        verify(rows).insert(inserted.capture());
        assertEquals(1L, inserted.getValue().getMenuId());
        assertEquals(7L, inserted.getValue().getUserId());
        var invalid = new QuickNavSaveReq.Item();
        invalid.setMenuId(1L);
        invalid.setSortOrder(0);
        invalid.setIsEnabled(1);
        req.setItems(List.of(invalid));
        assertThrows(IllegalArgumentException.class, () -> service.saveMy(7L, List.of("user"), req, MenuClient.MOBILE));
    }
}
