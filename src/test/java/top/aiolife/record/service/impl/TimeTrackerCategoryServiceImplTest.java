package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.util.List;
import java.util.function.Supplier;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.record.api.TimeTrackerCategoryAdminController;
import top.aiolife.record.api.TimeTrackerCategoryController;
import top.aiolife.record.mapper.ITimeTrackerCategoryMapper;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.req.TimeTrackerCategoryAdminUpdateReq;
import top.aiolife.record.pojo.req.TimeTrackerCategoryUpdateReq;
import top.aiolife.record.service.TimeTrackerCategoryCache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static top.aiolife.support.MockMatchers.anyWrapper;

class TimeTrackerCategoryServiceImplTest {

    private TimeTrackerCategoryServiceImpl newService() {
        var cache = mock(TimeTrackerCategoryCache.class);
        when(cache.list(any(), any()))
                .thenAnswer(invocation -> invocation
                        .<Supplier<List<TimeTrackerCategoryEntity>>>getArgument(1)
                        .get());
        var service = new TimeTrackerCategoryServiceImpl(cache);
        ReflectionTestUtils.setField(service, "baseMapper", mock(ITimeTrackerCategoryMapper.class));
        return service;
    }

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant builderAssistant =
                new MapperBuilderAssistant(new MybatisConfiguration(), "TimeTrackerCategoryServiceImplTest");
        TableInfoHelper.initTableInfo(builderAssistant, TimeTrackerCategoryEntity.class);
    }

    @Test
    void createCategory_shouldAppendAfterLastVisibleCategoryWhenSortIsMissing() {
        TimeTrackerCategoryServiceImpl service = spy(newService());
        TimeTrackerCategoryEntity lastCategory = new TimeTrackerCategoryEntity();
        lastCategory.setSortOrder(999);
        TimeTrackerCategoryEntity newCategory = new TimeTrackerCategoryEntity();

        doReturn(List.of(lastCategory)).when(service).listUserVisibleCategories(13L);
        doReturn(true).when(service).save(any(TimeTrackerCategoryEntity.class));

        service.createCategory(newCategory, 13L);

        assertEquals(1009, newCategory.getSortOrder());
        assertEquals(0, newCategory.getIsTrackTime());
        assertEquals(1, newCategory.getIsEnabled());
    }

    @Test
    void adminCreateCategory_shouldAppendAfterLastPublicCategoryWhenSortIsMissing() {
        TimeTrackerCategoryServiceImpl service = spy(newService());
        TimeTrackerCategoryEntity lastCategory = new TimeTrackerCategoryEntity();
        lastCategory.setSortOrder(140);
        TimeTrackerCategoryEntity newCategory = new TimeTrackerCategoryEntity();

        doReturn(List.of(lastCategory)).when(service).listAllCategories();
        doReturn(true).when(service).save(any(TimeTrackerCategoryEntity.class));

        service.adminCreateCategory(newCategory);

        assertEquals(150, newCategory.getSortOrder());
        assertEquals(0, newCategory.getIsTrackTime());
        assertEquals(1, newCategory.getIsEnabled());
    }

    @Test
    void updateCategory_shouldStoreEffectiveNonNullFieldsWhenCreatingOverride() {
        TimeTrackerCategoryServiceImpl service = spy(newService());
        TimeTrackerCategoryEntity template = createPublicCategory();
        TimeTrackerCategoryEntity updates = new TimeTrackerCategoryEntity();
        updates.setIsTrackTime(0);

        doReturn(template).when(service).getById(template.getId());
        doReturn(null).when(service).getOne(anyWrapper());
        doReturn(true).when(service).save(any(TimeTrackerCategoryEntity.class));

        service.updateCategory(template.getId(), updates, 13L);

        ArgumentCaptor<TimeTrackerCategoryEntity> captor = ArgumentCaptor.forClass(TimeTrackerCategoryEntity.class);
        verify(service).save(captor.capture());
        TimeTrackerCategoryEntity saved = captor.getValue();

        assertEquals(13L, saved.getUserId());
        assertEquals(template.getId(), saved.getTemplateId());
        assertNull(saved.getName());
        assertNull(saved.getColor());
        assertEquals(0, saved.getIsTrackTime());
        assertEquals(template.getSortOrder(), saved.getSortOrder());
        assertEquals(template.getIsEnabled(), saved.getIsEnabled());
        assertEquals(0, saved.getIsDeleted());
    }

    @Test
    void updateCategory_shouldKeepExplicitZeroSortWhenCreatingSortOverride() {
        TimeTrackerCategoryServiceImpl service = spy(newService());
        TimeTrackerCategoryEntity template = createPublicCategory();
        TimeTrackerCategoryEntity updates = new TimeTrackerCategoryEntity();
        updates.setSortOrder(0);

        doReturn(template).when(service).getById(template.getId());
        doReturn(null).when(service).getOne(anyWrapper());
        doReturn(true).when(service).save(any(TimeTrackerCategoryEntity.class));

        service.updateCategory(template.getId(), updates, 13L);

        ArgumentCaptor<TimeTrackerCategoryEntity> captor = ArgumentCaptor.forClass(TimeTrackerCategoryEntity.class);
        verify(service).save(captor.capture());
        assertEquals(0, captor.getValue().getSortOrder());
    }

    @Test
    void updateCategory_shouldStoreNonNullValueWhenValueMatchesTemplate() {
        TimeTrackerCategoryServiceImpl service = spy(newService());
        TimeTrackerCategoryEntity template = createPublicCategory();
        TimeTrackerCategoryEntity existingOverride = new TimeTrackerCategoryEntity();
        existingOverride.setId(99L);
        existingOverride.setTemplateId(template.getId());
        existingOverride.setSortOrder(0);
        TimeTrackerCategoryEntity updates = new TimeTrackerCategoryEntity();
        updates.setSortOrder(template.getSortOrder());

        doReturn(template).when(service).getById(template.getId());
        doReturn(existingOverride).when(service).getOne(anyWrapper());
        doReturn(true).when(service).update(anyWrapper());

        service.updateCategory(template.getId(), updates, 13L);

        ArgumentCaptor<Wrapper<TimeTrackerCategoryEntity>> captor = ArgumentCaptor.captor();
        verify(service).update(captor.capture());
        LambdaUpdateWrapper<TimeTrackerCategoryEntity> wrapper =
                (LambdaUpdateWrapper<TimeTrackerCategoryEntity>) captor.getValue();
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("sort_order="));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(template.getSortOrder()));
    }

    @Test
    void 未编辑公共分类不会新增个人覆盖() {
        var service = spy(newService());
        doReturn(createPublicCategory()).when(service).getById(5L);
        doReturn(null).when(service).getOne(anyWrapper());
        var request = new TimeTrackerCategoryUpdateReq();
        request.setId(5L);
        new TimeTrackerCategoryController(service).update("13", request);
        verify(service, never()).save(any(TimeTrackerCategoryEntity.class));
    }

    @Test
    void 个人覆盖清空描述继承公共值且关闭跟随后保留原父级() {
        var service = spy(newService());
        var template = createPublicCategory();
        template.setParentId(8L);
        var override = new TimeTrackerCategoryEntity();
        override.setId(99L);
        override.setInheritParent(true);
        doReturn(template).when(service).getById(5L);
        doReturn(override).when(service).getOne(anyWrapper());
        doReturn(true).when(service).update(anyWrapper());
        var request = new TimeTrackerCategoryUpdateReq();
        request.setId(5L);
        request.setDescription(null);
        request.setInheritParent(false);
        request.setIsEnabled(0);
        new TimeTrackerCategoryController(service).update("13", request);
        ArgumentCaptor<Wrapper<TimeTrackerCategoryEntity>> captor = ArgumentCaptor.captor();
        verify(service).update(captor.capture());
        var wrapper = (LambdaUpdateWrapper<TimeTrackerCategoryEntity>) captor.getValue();
        assertTrue(wrapper.getSqlSet().contains("description="));
        assertFalse(wrapper.getSqlSet().contains("icon="));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(8L));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(false));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(0));
    }

    @Test
    void 管理员清空父级和图标不修改描述() {
        var service = spy(newService());
        doReturn(createPublicCategory()).when(service).getById(5L);
        doReturn(true).when(service).update(any(TimeTrackerCategoryEntity.class), anyWrapper());
        var request = new TimeTrackerCategoryAdminUpdateReq();
        request.setParentId(null);
        request.setIcon(null);
        new TimeTrackerCategoryAdminController(service).adminUpdate("5", request);
        ArgumentCaptor<Wrapper<TimeTrackerCategoryEntity>> captor = ArgumentCaptor.captor();
        verify(service).update(any(TimeTrackerCategoryEntity.class), captor.capture());
        var wrapper = (LambdaUpdateWrapper<TimeTrackerCategoryEntity>) captor.getValue();
        assertTrue(wrapper.getSqlSet().contains("parent_id="));
        assertTrue(wrapper.getSqlSet().contains("icon="));
        assertFalse(wrapper.getSqlSet().contains("description="));
    }

    private TimeTrackerCategoryEntity createPublicCategory() {
        TimeTrackerCategoryEntity category = new TimeTrackerCategoryEntity();
        category.setId(5L);
        category.setUserId(null);
        category.setName("娱乐");
        category.setColor("#eb2f96");
        category.setIcon("tabler:pacman");
        category.setDescription("休闲娱乐");
        category.setIsTrackTime(1);
        category.setSortOrder(110);
        category.setIsEnabled(1);
        category.setIsDeleted(0);
        return category;
    }
}
