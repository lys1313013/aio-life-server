package top.aiolife.database;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.household.pojo.query.HouseholdQuery;
import top.aiolife.household.pojo.req.HouseholdCreateReq;
import top.aiolife.household.service.HouseholdService;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.VideoCoverStorage;
import top.aiolife.record.service.impl.UserDictDataServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest(classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import({HouseholdService.class, UserDictDataServiceImpl.class, UserDictDataCache.class, RecordImageService.class})
@Transactional
class HouseholdIntegrationTest {
    @Autowired HouseholdService items;
    @Autowired UserDictDataService dict;
    @MockitoBean(name = "cacheManager") org.springframework.cache.CacheManager cache;
    @MockitoBean DistributedLockExecutor locks;
    @MockitoBean VideoCoverStorage storage;

    private UserDictDataEntity category(String name, Long parent) {
        var row = new UserDictDataEntity();
        row.setDictType("household_type");
        row.setDictLabel(name);
        row.setParentId(parent);
        row.setIsEnabled(1);
        return row;
    }

    @Test void 二级分类校验层级归属与同级排序() {
        var root = category("测试", null);
        dict.createDictData(root, 91L);
        var child = category("子项", root.getId());
        dict.createDictData(child, 91L);
        assertThrows(IllegalArgumentException.class, () -> dict.createDictData(category("三级", child.getId()), 91L));
        assertThrows(IllegalArgumentException.class, () -> dict.createDictData(category("非本人", root.getId()), 92L));
        assertThrows(IllegalArgumentException.class, () -> dict.createBaseDictData(category("公共", root.getId())));
        var device = category("设备", root.getId());
        device.setDictType("device_type");
        assertThrows(IllegalArgumentException.class, () -> dict.createDictData(device, 91L));
        assertThrows(IllegalArgumentException.class, () -> dict.deleteDictData(root.getId(), 91L));
        assertEquals(1, dict.pageVisibleDictData(91, "household_type", null, root.getId(), null, 1, 20).getTotal());
        var preset = category("预设", null);
        dict.createBaseDictData(preset);
        var nested = category("子分类", preset.getId());
        dict.createBaseDictData(nested);
        assertThrows(IllegalArgumentException.class, () -> dict.reSortBaseDictData("household_type",
                nested.getId(), preset.getId(), "before"));
    }

    @Test void 多件独立使用与个人覆盖及停用后的历史展示() {
        when(locks.tryRun(anyString(), any())).thenAnswer(call -> { call.getArgument(1, Runnable.class).run(); return true; });
        var root = category("护理", null);
        dict.createBaseDictData(root);
        var child = category("牙膏", root.getId());
        dict.createDictData(child, 91L);
        var form = new HouseholdCreateReq();
        form.setName("薄荷牙膏");
        form.setQuantity(3);
        form.setStatus(0);
        form.setTypeId(child.getId());
        form.setPurchasePrice(BigDecimal.ZERO);
        var saved = items.create(91, form);
        assertEquals(3, saved.size());
        assertThrows(IllegalArgumentException.class, () -> items.create(92, form));
        var id = saved.getFirst().getId();
        assertThrows(IllegalArgumentException.class, () -> items.remove(92, id));
        assertThrows(IllegalArgumentException.class, () -> dict.deleteDictData(child.getId(), 91L));
        var override = category("口腔", null);
        override.setIsEnabled(0);
        dict.updateDictData(root.getId(), override, 91L);
        assertThrows(IllegalArgumentException.class, () -> items.create(91, form));
        var filter = new HouseholdQuery();
        filter.setTypeId(root.getId());
        filter.setKeyword("薄荷");
        var query = new CommonQuery<HouseholdQuery>();
        query.setCondition(filter);
        query.setPageSize(2);
        assertEquals(3L, items.page(91, query).getTotal());
        assertEquals(0L, items.page(92, query).getTotal());
        form.setPurchasePrice(null);
        form.setStatus(1);
        form.setStartDate(LocalDate.of(2026, 12, 1));
        assertEquals("口腔 / 牙膏", items.update(91, id, form).getTypeName());
        filter.setStatus(1);
        var page = items.page(91, query);
        assertEquals(1L, page.getTotal());
        assertNull(page.getItems().getFirst().getPurchasePrice());
        items.remove(91, id);
        assertEquals(0L, items.page(91, query).getTotal());
    }
}
