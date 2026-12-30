package top.aiolife.security;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.core.ApiRequestFixtures;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.record.api.EventRecordController;
import top.aiolife.record.api.HonorRecordController;
import top.aiolife.record.api.TaskController;
import top.aiolife.record.api.ThoughtController;
import top.aiolife.record.mapper.IEventRecordMapper;
import top.aiolife.record.mapper.IHonorRecordMapper;
import top.aiolife.record.mapper.ITaskMapper;
import top.aiolife.record.mapper.ITaskProjectMapper;
import top.aiolife.record.mapper.ITaskStepMapper;
import top.aiolife.record.mapper.IThoughtMapper;
import top.aiolife.record.mapper.ITimeTrackerCategoryMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.entity.EventRecordEntity;
import top.aiolife.record.pojo.entity.HonorRecordEntity;
import top.aiolife.record.pojo.entity.TaskEntity;
import top.aiolife.record.pojo.entity.TaskProjectEntity;
import top.aiolife.record.pojo.entity.TaskStepEntity;
import top.aiolife.record.pojo.entity.ThoughtEntity;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.req.EventRecordUpdateReq;
import top.aiolife.record.pojo.req.HonorRecordUpdateReq;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskDeleteReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.ThoughtUpdateReq;
import top.aiolife.record.pojo.req.UserDictDataUpdateReq;
import top.aiolife.record.service.EventRecordService;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.ThoughtCreationService;
import top.aiolife.record.service.TimeTrackerCategoryCache;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.record.service.impl.TaskServiceImpl;
import top.aiolife.record.service.impl.TimeTrackerCategoryServiceImpl;
import top.aiolife.record.service.impl.UserDictDataServiceImpl;
import top.aiolife.scheduling.api.ScheduledJobController;
import top.aiolife.support.AttachmentTestFixtures;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static top.aiolife.support.MockMatchers.anyWrapper;

/** 使用两个虚构 owner，检查越权请求不会进入不受约束的写入/副作用。无 Spring 或外部服务。 */
class PermissionMutationTest {
    private static final String FILE_KEY = AttachmentTestFixtures.key("permission-mutation");

    @BeforeAll
    static void tables() {
        for (Class<?> type : List.of(
                TaskEntity.class,
                TaskProjectEntity.class,
                TaskStepEntity.class,
                ThoughtEntity.class,
                EventRecordEntity.class,
                AttachmentEntity.class,
                HonorRecordEntity.class,
                TimeTrackerCategoryEntity.class,
                UserDictDataEntity.class)) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), type.getName()), type);
        }
    }

    @Test
    void privateCategory_cannotBecomePublicOrAnotherUsersRecord() {
        for (long injectedOwner : List.of(0L, 22L)) {
            var service = spy(new TimeTrackerCategoryServiceImpl(mock(TimeTrackerCategoryCache.class)));
            ReflectionTestUtils.setField(service, "baseMapper", mock(ITimeTrackerCategoryMapper.class));
            var existing = new TimeTrackerCategoryEntity();
            existing.setId(7L);
            existing.setUserId(11L);
            var updates = new TimeTrackerCategoryEntity();
            updates.setUserId(injectedOwner);
            updates.setTemplateId(99L);
            updates.setName("本人分类");
            doReturn(existing).when(service).getById(7L);
            doReturn(true).when(service).update(any(TimeTrackerCategoryEntity.class), anyWrapper());
            service.updateCategory(7L, updates, 11L);
            assertEquals(11L, updates.getUserId());
            assertNull(updates.getTemplateId());
            ArgumentCaptor<Wrapper<TimeTrackerCategoryEntity>> query = ArgumentCaptor.captor();
            verify(service).update(eq(updates), query.capture());
            assertTrue(query.getValue().getSqlSegment().contains("user_id"));
            verify(service, never()).updateById(any(TimeTrackerCategoryEntity.class));
        }
    }

    @Test
    void privateDictionary_cannotChangeOwnerOrTemplate() {
        var service =
                spy(new UserDictDataServiceImpl(mock(UserDictDataCache.class), mock(DistributedLockExecutor.class)));
        var existing = new UserDictDataEntity();
        existing.setId(7L);
        existing.setUserId(11L);
        var request = new UserDictDataUpdateReq();
        request.setId(7L);
        request.setTemplateId(99L);
        doReturn(existing).when(service).getById(7L);
        doReturn(true).when(service).update(any(UserDictDataEntity.class), anyWrapper());
        service.updateDictData(request, 11L);
        var applied = ArgumentCaptor.forClass(UserDictDataEntity.class);
        verify(service).update(applied.capture(), anyWrapper());
        var updates = applied.getValue();
        assertEquals(11L, updates.getUserId());
        assertNull(updates.getTemplateId());
        verify(service, never()).updateById(any(UserDictDataEntity.class));
    }

    @Test
    void foreignParentCategory_isRejectedBeforeWriting() {
        var service = spy(new TimeTrackerCategoryServiceImpl(mock(TimeTrackerCategoryCache.class)));
        ReflectionTestUtils.setField(service, "baseMapper", mock(ITimeTrackerCategoryMapper.class));
        var foreign = new TimeTrackerCategoryEntity();
        foreign.setUserId(22L);
        doReturn(foreign).when(service).getById(7L);
        assertThrows(RuntimeException.class, () -> service.updateCategory(7L, new TimeTrackerCategoryEntity(), 11L));
        verify(service, never()).update(any(TimeTrackerCategoryEntity.class), anyWrapper());
    }

    @Test
    void 他人任务不能改阶段或勾选步骤() {
        var tasks = mock(ITaskMapper.class);
        var steps = mock(ITaskStepMapper.class);
        var controller = new TaskController(new TaskServiceImpl(tasks, mock(ITaskProjectMapper.class), steps));
        var request = new TaskStateReq();
        request.setVersion(0);
        request.setStepId(8L);
        request.setIsCompleted(1);
        assertThrows(ApiException.class, () -> controller.state("11", "7", request));
        verify(tasks).lock(11L, 7L);
        verifyNoMoreInteractions(tasks);
        verifyNoInteractions(steps);
    }

    @Test
    void 无权访问的项目不能接收任务() {
        var tasks = mock(ITaskMapper.class);
        var projects = mock(ITaskProjectMapper.class);
        var steps = mock(ITaskStepMapper.class);
        var controller = new TaskController(new TaskServiceImpl(tasks, projects, steps));
        var request = new TaskCreateReq();
        request.setTitle("独立任务");
        request.setProjectId(7L);
        request.setPriority(0);
        request.setStatus(0);
        request.setIsStarred(0);
        request.setSteps(List.of());
        assertThrows(ApiException.class, () -> controller.create("11", request));
        verify(projects).lock(11L, 7L);
        verifyNoInteractions(tasks, steps);
    }

    @Test
    void 无权删除的项目不会解除任务归属() {
        var tasks = mock(ITaskMapper.class);
        var projects = mock(ITaskProjectMapper.class);
        var steps = mock(ITaskStepMapper.class);
        var controller = new TaskController(new TaskServiceImpl(tasks, projects, steps));
        var request = new TaskDeleteReq();
        request.setVersion(0);
        assertThrows(ApiException.class, () -> controller.deleteProject("11", "7", request));
        verify(projects).lock(11L, 7L);
        verifyNoMoreInteractions(projects);
        verifyNoInteractions(tasks, steps);
    }

    @Test
    void thoughtRemarkUpdateRequiresOwner() {
        var thoughts = mock(IThoughtMapper.class);
        var service = new top.aiolife.record.service.impl.ThoughtServiceImpl(thoughts);
        var controller = new ThoughtController(service, mock(ThoughtCreationService.class));
        var request = new ThoughtUpdateReq();
        request.setRemark("测试备注");
        assertThrows(IllegalArgumentException.class, () -> controller.update("11", "7", request));

        var saved = ArgumentCaptor.forClass(ThoughtEntity.class);
        ArgumentCaptor<Wrapper<ThoughtEntity>> query = ArgumentCaptor.captor();
        verify(thoughts).update(saved.capture(), query.capture());
        assertEquals(11L, saved.getValue().getUserId());
        assertEquals(7L, saved.getValue().getId());
        assertEquals("测试备注", saved.getValue().getRemark());
        assertTrue(query.getValue().getSqlSegment().contains("user_id"));
    }

    @Test
    void missingBusinessUpdate_neverBindsAttachments() {
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(11L);
            var files = mock(IAttachmentService.class);
            var eventRecord = new EventRecordEntity();
            eventRecord.setId(99L);
            eventRecord.setCreateUser(22L);
            eventRecord.setFileIds(List.of(FILE_KEY));
            var eventRecordMapper = mock(IEventRecordMapper.class);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new EventRecordController(new EventRecordService(eventRecordMapper, files))
                            .updateEventRecord(
                                    "11", ApiRequestFixtures.request(eventRecord, EventRecordUpdateReq.class)));
            var eventRecordUpdate = ArgumentCaptor.forClass(EventRecordEntity.class);
            verify(eventRecordMapper).update(eventRecordUpdate.capture(), anyWrapper());
            assertNull(eventRecordUpdate.getValue().getCreateUser());
            assertNull(eventRecordUpdate.getValue().getUserId());
            var honor = new HonorRecordEntity();
            honor.setId(99L);
            honor.setFileIds(List.of(FILE_KEY));
            var honorService = new top.aiolife.record.service.impl.HonorRecordServiceImpl(files);
            ReflectionTestUtils.setField(honorService, "baseMapper", mock(IHonorRecordMapper.class));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new HonorRecordController(honorService)
                            .updateHonorRecord("11", ApiRequestFixtures.request(honor, HonorRecordUpdateReq.class)));
            verifyNoInteractions(files);
        }
    }

    @Test
    void successfulBusinessUpdate_stillBindsOwnAttachments() {
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(11L);
            var files = mock(IAttachmentService.class);
            var mapper = mock(IEventRecordMapper.class);
            when(mapper.update(any(EventRecordEntity.class), anyWrapper())).thenReturn(1);
            // 附件同步会先查询当前用户拥有的文件，再执行绑定。
            var ownedFile = new AttachmentEntity();
            ownedFile.setId("31");
            ownedFile.setFileKey(FILE_KEY);
            ownedFile.setUserId(11L);
            when(files.list(anyWrapper())).thenReturn(List.of(ownedFile));
            var input = new EventRecordEntity();
            input.setId(7L);
            input.setFileIds(List.of(FILE_KEY));
            new EventRecordController(new EventRecordService(mapper, files))
                    .updateEventRecord("11", ApiRequestFixtures.request(input, EventRecordUpdateReq.class));
            ArgumentCaptor<Wrapper<AttachmentEntity>> query = ArgumentCaptor.captor();
            verify(files).list(query.capture());
            assertTrue(query.getValue().getSqlSegment().contains("file_key IN"));
            assertTrue(query.getValue().getSqlSegment().contains("user_id ="));
            assertTrue(((AbstractWrapper<?, ?, ?>) query.getValue())
                    .getParamNameValuePairs()
                    .values()
                    .containsAll(List.of(FILE_KEY, 11L)));
            assertFalse(((AbstractWrapper<?, ?, ?>) query.getValue())
                    .getParamNameValuePairs()
                    .values()
                    .contains(ownedFile.getId()));
            verify(files).bindBizId(List.of(FILE_KEY), "event_record", 7L);
        }
    }

    @Test
    void globalNotification_requiresAdmin() throws Exception {
        var role = ScheduledJobController.class.getAnnotation(SaCheckRole.class);
        assertNotNull(role);
        assertArrayEquals(new String[] {"admin"}, role.value());
    }
}
