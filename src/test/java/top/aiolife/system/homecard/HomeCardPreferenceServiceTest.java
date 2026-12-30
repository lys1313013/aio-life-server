package top.aiolife.system.homecard;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import top.aiolife.system.mapper.HomeCardPreferenceMapper;
import top.aiolife.system.pojo.entity.HomeCardPreferenceEntity;
import top.aiolife.system.pojo.vo.MenuVisualsVO;
import top.aiolife.system.service.HomeCardCatalog;
import top.aiolife.system.service.HomeCardPreferenceService;
import top.aiolife.system.service.MenuVisualService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HomeCardPreferenceServiceTest {
    HomeCardPreferenceMapper mapper;
    HomeCardPreferenceService service;
    Map<Long, HomeCardPreferenceEntity> rows;
    long nextId;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        mapper = mock(HomeCardPreferenceMapper.class);
        var visuals = mock(MenuVisualService.class);
        when(visuals.get(anyLong(), any())).thenReturn(new MenuVisualsVO(List.of(), Map.of(), null));
        service = new HomeCardPreferenceService(mapper, visuals);
        rows = new HashMap<>();
        nextId = 1;
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomeCardPreferenceEntity.class);
        when(mapper.lockUser(anyLong())).thenAnswer(call -> call.getArgument(0));
        when(mapper.selectList(any())).thenAnswer(call -> {
            LambdaQueryWrapper<HomeCardPreferenceEntity> query = call.getArgument(0);
            assertEquals("(user_id = #{ew.paramNameValuePairs.MPGENVAL1})", query.getSqlSegment());
            long owner = ((Number) query.getParamNameValuePairs().get("MPGENVAL1")).longValue();
            return rows.values().stream()
                    .filter(row -> row.getUserId() == owner)
                    .toList();
        });
        when(mapper.insert(any(HomeCardPreferenceEntity.class))).thenAnswer(call -> {
            HomeCardPreferenceEntity row = call.getArgument(0);
            row.setId(nextId++);
            rows.put(row.getId(), row);
            return 1;
        });
        when(mapper.updateById(any(HomeCardPreferenceEntity.class))).thenReturn(1);
        when(mapper.reset(anyLong())).thenAnswer(call -> {
            long user = call.getArgument(0);
            rows.values().removeIf(row -> row.getUserId() == user);
            return 1;
        });
    }

    @Test
    void defaults_读取不写库且两类卡片独立注册() {
        var cards = service.get(7);
        assertEquals(HomeCardCatalog.ALL.size(), cards.size());
        assertEquals(0, cards.stream().filter(card -> card.isEnabled() == 0).count());
        assertTrue(cards.stream()
                .filter(card -> List.of(
                                "section.memo",
                                "section.finance",
                                "section.income",
                                "section.expense",
                                "section.video",
                                "section.device")
                        .contains(card.cardKey()))
                .allMatch(card -> card.isEnabled() == 1));
        assertEquals(
                6,
                cards.stream().filter(card -> card.group().equals("overview")).count());
        assertEquals(
                HomeCardCatalog.ALL.size(),
                cards.stream().filter(card -> card.isEnabled() == 1).count());
        verify(mapper, never()).insert(any(HomeCardPreferenceEntity.class));
    }

    @Test
    void sectionOrder_阅读观影默认相邻且允许用户将运动移到中间() {
        var defaults = service.get(7).stream()
                .filter(card -> card.group().equals("section"))
                .map(card -> card.cardKey())
                .toList();
        int reading = defaults.indexOf("section.reading");
        assertTrue(reading >= 0);
        assertEquals(
                List.of("section.reading", "section.movie", "section.exercise", "section.membership"),
                defaults.subList(reading, reading + 4));

        var custom = new ArrayList<>(defaults);
        Collections.swap(custom, reading + 1, reading + 2);
        service.reorder(7, "section", custom);
        assertEquals(
                custom,
                service.get(7).stream()
                        .filter(card -> card.group().equals("section"))
                        .map(card -> card.cardKey())
                        .toList());
        assertEquals(
                defaults,
                service.reset(7).stream()
                        .filter(card -> card.group().equals("section"))
                        .map(card -> card.cardKey())
                        .toList());
    }

    @Test
    void toggle_用户隔离且不会连带隐藏同业务详情卡() {
        service.toggle(7, "overview.github", 0);
        assertFalse(service.get(7).stream()
                        .filter(card -> card.cardKey().equals("overview.github"))
                        .findFirst()
                        .orElseThrow()
                        .isEnabled()
                == 1);
        assertTrue(service.get(7).stream()
                        .filter(card -> card.cardKey().equals("section.github"))
                        .findFirst()
                        .orElseThrow()
                        .isEnabled()
                == 1);
        assertEquals(
                HomeCardCatalog.ALL.size(),
                service.get(8).stream().filter(card -> card.isEnabled() == 1).count());
        var order = inOrder(mapper);
        order.verify(mapper).lockUser(7);
        order.verify(mapper).selectList(any());
        order.verify(mapper).insert(any(HomeCardPreferenceEntity.class));
    }

    @Test
    void reorder_完整分组排序保留开关且不改另一组() {
        service.toggle(7, "overview.github", 0);
        var keys = new ArrayList<>(HomeCardCatalog.ALL.stream()
                .filter(card -> card.group().equals("overview"))
                .map(HomeCardCatalog.Definition::cardKey)
                .toList());
        Collections.reverse(keys);
        var result = service.reorder(7, "overview", keys);
        assertEquals(
                keys,
                result.stream()
                        .filter(card -> card.group().equals("overview"))
                        .map(card -> card.cardKey())
                        .toList());
        assertFalse(result.stream()
                        .filter(card -> card.cardKey().equals("overview.github"))
                        .findFirst()
                        .orElseThrow()
                        .isEnabled()
                == 1);
        assertEquals(
                HomeCardCatalog.ALL.stream()
                        .filter(card -> card.group().equals("section"))
                        .map(HomeCardCatalog.Definition::cardKey)
                        .toList(),
                result.stream()
                        .filter(card -> card.group().equals("section"))
                        .map(card -> card.cardKey())
                        .toList());
        service.toggle(7, "overview.github", 1);
        assertEquals(
                keys,
                service.get(7).stream()
                        .filter(card -> card.group().equals("overview"))
                        .map(card -> card.cardKey())
                        .toList());
    }

    @Test
    void invalid_未知重复遗漏跨组排序在写入前拒绝() {
        assertThrows(IllegalArgumentException.class, () -> service.toggle(7, "custom.sql", 1));
        assertThrows(IllegalArgumentException.class, () -> service.reorder(7, "unknown", List.of()));
        assertThrows(IllegalArgumentException.class, () -> service.reorder(7, "overview", List.of("overview.github")));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.reorder(7, "overview", Collections.nCopies(5, "overview.github")));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.reorder(
                        7,
                        "overview",
                        List.of(
                                "overview.github",
                                "overview.read",
                                "overview.shanbay",
                                "overview.exercise",
                                "section.watched")));
        verify(mapper, never()).lockUser(anyLong());
    }

    @Test
    void reset_仅恢复当前用户且重复恢复后可再保存() {
        service.toggle(7, "section.goal", 0);
        service.toggle(8, "section.goal", 0);
        service.reset(7);
        service.reset(7);
        service.toggle(7, "section.reading", 0);
        assertFalse(service.get(8).stream()
                        .filter(card -> card.cardKey().equals("section.goal"))
                        .findFirst()
                        .orElseThrow()
                        .isEnabled()
                == 1);
        assertTrue(service.get(7).stream()
                        .filter(card -> card.cardKey().equals("section.goal"))
                        .findFirst()
                        .orElseThrow()
                        .isEnabled()
                == 1);
        assertEquals(2, rows.size());
        service.toggle(7, "section.memo", 0);
        assertFalse(service.get(7).stream()
                        .filter(card -> card.cardKey().equals("section.memo"))
                        .findFirst()
                        .orElseThrow()
                        .isEnabled()
                == 1);
        assertTrue(service.get(7).stream()
                        .filter(card -> card.cardKey().equals("section.finance"))
                        .findFirst()
                        .orElseThrow()
                        .isEnabled()
                == 1);
        assertTrue(service.reset(7).stream().allMatch(card -> card.isEnabled() == 1));
    }

    @Test
    void 提醒默认不选且不会被展示开关排序和布局重置覆盖() {
        assertTrue(service.enabledOverview(7).stream().noneMatch(HomeCardPreferenceService.Overview::selected));
        service.setReminder(7, "overview.exercise", 1);
        service.toggle(7, "overview.exercise", 0);
        assertTrue(service.enabledOverview(7).stream().noneMatch(HomeCardPreferenceService.Overview::selected));
        assertThrows(IllegalArgumentException.class, () -> service.setReminder(7, "overview.exercise", 1));
        assertThrows(IllegalArgumentException.class, () -> service.setReminder(7, "section.exercise", 1));
        service.reset(7);
        assertTrue(service.enabledOverview(7).stream()
                .anyMatch(card -> card.selected() && card.cardKey().equals("overview.exercise")));
        assertTrue(service.enabledOverview(8).stream().noneMatch(HomeCardPreferenceService.Overview::selected));
        service.setReminder(7, "overview.exercise", 0);
        assertTrue(service.enabledOverview(7).stream().noneMatch(HomeCardPreferenceService.Overview::selected));
    }

    @Test
    void deletedUser_不能修改配置() {
        when(mapper.lockUser(9)).thenReturn(null);
        assertThrows(IllegalArgumentException.class, () -> service.toggle(9, "section.goal", 1));
        verify(mapper, never()).insert(any(HomeCardPreferenceEntity.class));
    }
}
