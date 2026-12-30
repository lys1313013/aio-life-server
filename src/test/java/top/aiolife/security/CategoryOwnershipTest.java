package top.aiolife.security;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.impl.TimeRecordServiceImpl;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.wardrobe.mapper.WardrobeCategoryMapper;
import top.aiolife.wardrobe.pojo.entity.WardrobeCategoryEntity;
import top.aiolife.wardrobe.pojo.entity.WardrobeItemEntity;
import top.aiolife.wardrobe.pojo.req.WardrobeItemReq;
import top.aiolife.wardrobe.service.impl.WardrobeItemServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static top.aiolife.support.MockMatchers.anyWrapper;

class CategoryOwnershipTest {
    @BeforeAll
    static void tables() {
        for (Class<?> type : List.of(TimeTrackerCategoryEntity.class, WardrobeCategoryEntity.class)) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), type.getName()), type);
        }
    }

    @Test
    void foreignTimeCategory_isRejectedBeforeRecordSave() {
        var categories = mock(ITimeTrackerCategoryService.class);
        var service = spy(new TimeRecordServiceImpl(
                null, null, null, null, null, null, categories, mock(SecondaryLockGuard.class), null));
        var req = new TimeRecordReq();
        req.setCategoryId("22");
        req.setStartMinute(60);
        req.setEndMinute(119);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(11L);
            assertThrows(IllegalArgumentException.class, () -> service.saveTimeRecord(11L, req));
            verify(service, never()).save(any(TimeRecordEntity.class));
            ArgumentCaptor<Wrapper<TimeTrackerCategoryEntity>> query = ArgumentCaptor.captor();
            verify(categories).count(query.capture());
            String sql = query.getValue().getSqlSegment();
            assertTrue(sql.contains("user_id"));
            assertTrue(sql.contains(" OR "));
        }
    }

    @Test
    void allowedTimeCategory_preservesNormalSave() {
        var categories = mock(ITimeTrackerCategoryService.class);
        when(categories.count(anyWrapper())).thenReturn(1L);
        var visible = new TimeTrackerCategoryEntity();
        visible.setId(22L);
        when(categories.listUserVisibleCategories(11L)).thenReturn(List.of(visible));
        var service = spy(new TimeRecordServiceImpl(
                null, null, null, null, null, null, categories, mock(SecondaryLockGuard.class), null));
        doAnswer(call -> {
                    TimeRecordEntity entity = call.getArgument(0);
                    assertEquals(11L, entity.getUserId());
                    entity.setId(7L);
                    return true;
                })
                .when(service)
                .save(any(TimeRecordEntity.class));
        var req = new TimeRecordReq();
        req.setCategoryId("22");
        req.setStartMinute(60);
        req.setEndMinute(119);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(11L);
            assertEquals("7", service.saveTimeRecord(11L, req));
        }
    }

    @Test
    void foreignWardrobeCategory_isRejectedForCreateAndUpdate() {
        var categories = mock(WardrobeCategoryMapper.class);
        var service = spy(new WardrobeItemServiceImpl(categories, org.mockito.Mockito.mock(RecordImageService.class)));
        var req = new WardrobeItemReq();
        req.setCategoryId(22L);
        req.setId(7L);
        var existing = new WardrobeItemEntity();
        existing.setUserId(11L);
        doReturn(existing).when(service).getById(7L);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(11L);
            assertThrows(IllegalArgumentException.class, () -> service.saveItem(11L, req));
            assertThrows(IllegalArgumentException.class, () -> service.updateItem(11L, req));
            verify(service, never()).save(any(WardrobeItemEntity.class));
            verify(service, never()).updateById(any(WardrobeItemEntity.class));
        }
    }
}
