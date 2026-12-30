package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.record.mapper.IIncomeMapper;
import top.aiolife.record.mapper.UserDictDataMapper;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.req.UserDictDataAdminUpdateReq;
import top.aiolife.record.pojo.req.UserDictDataUpdateReq;
import top.aiolife.record.pojo.vo.ExpStaByYearVO;
import top.aiolife.record.pojo.vo.IncStaByYearVO;
import top.aiolife.record.service.ExpenseTagService;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.record.service.UserDictDataService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static top.aiolife.support.MockMatchers.anyWrapper;

/** 公共字典覆盖写入由 Redisson 锁串行化，锁忙时拒绝写入而不是依赖唯一索引兜底。 */
class UserDictDataOverrideLockTest {

    private static final String LOCK_KEY = "record:user-dict:override:1:7";

    private final UserDictDataMapper mapper = mock(UserDictDataMapper.class);
    private final UserDictDataCache cache = mock(UserDictDataCache.class);
    private final DistributedLockExecutor locks = mock(DistributedLockExecutor.class);
    private final UserDictDataServiceImpl service = spy(new UserDictDataServiceImpl(cache, locks));

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "dict"), UserDictDataEntity.class);
        when(mapper.lockCategory(7L)).thenAnswer(call -> service.getById(7L));
        when(locks.tryRun(anyString(), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return true;
        });
    }

    private UserDictDataEntity row(Long userId) {
        var row = new UserDictDataEntity();
        row.setId(7L);
        row.setUserId(userId);
        row.setDictType("exercise_type");
        row.setParentId(6L);
        row.setSortOrder(30);
        row.setIsDefault(1);
        return row;
    }

    private UserDictDataUpdateReq patch() {
        var request = new UserDictDataUpdateReq();
        request.setId(7L);
        request.setIcon("run");
        return request;
    }

    @Test
    void 私人收支分类拒绝空名并保留历史异常分类下的统计() {
        for (var type : List.of("exp_type", "income_type")) {
            var category = row(1L);
            category.setParentId(null);
            category.setDictType(type);
            assertThrows(IllegalArgumentException.class, () -> service.createDictData(category, 1L));
            category.setId(7L);
            category.setDictLabel("正常分类");
            doReturn(category).when(service).getById(7L);
            var update = patch();
            update.setDictLabel(null);
            assertThrows(IllegalArgumentException.class, () -> service.updateDictData(update, 1L));
        }
        var dict = mock(UserDictDataService.class);
        when(dict.listUserVisibleDictData(eq(1L), anyString())).thenReturn(List.of(row(1L)));
        var income = new IncomeServiceImpl(dict);
        var expenses = new ExpenseServiceImpl(dict, mock(ExpenseTagService.class));
        var in = mock(IIncomeMapper.class);
        var out = mock(IExpenseMapper.class);
        ReflectionTestUtils.setField(income, "baseMapper", in);
        ReflectionTestUtils.setField(expenses, "baseMapper", out);
        var credit = new IncStaByYearVO();
        credit.setYear(2026);
        credit.setMonth(1);
        credit.setTypeId(7L);
        var debit = new ExpStaByYearVO();
        debit.setYear(2026);
        debit.setMonth(1);
        debit.setTypeId(7L);
        when(in.statisticsByYear(1L)).thenReturn(List.of(credit));
        when(in.statisticsByMonth(1L)).thenReturn(List.of(credit));
        when(out.statisticsByYear(1L)).thenReturn(List.of(debit));
        when(out.statisticsByMonth(1L)).thenReturn(List.of(debit));
        assertEquals(
                "未命名分类",
                income.statisticsByYear(1L).getFirst().getDetail().getFirst().getTypeName());
        assertEquals(
                "未命名分类",
                income.statisticsByMonth(1L).getFirst().getDetail().getFirst().getTypeName());
        assertEquals(
                "未命名分类",
                expenses.statisticsByYear(1L).getFirst().getDetail().getFirst().getTypeName());
        assertEquals(
                "未命名分类",
                expenses.statisticsByMonth(1L).getFirst().getDetail().getFirst().getTypeName());
    }

    @Test
    void exercisePresetDefaultsApplyUntilUserExplicitlyOverridesMinutes() {
        var preset = row(null);
        var change = new UserDictDataAdminUpdateReq();
        change.setExtraData("{\"measureInMinutes\":true}");
        when(mapper.lockCategory(7L)).thenReturn(preset);
        doReturn(true).when(service).update(any(UserDictDataEntity.class), anyWrapper());
        service.updateBaseDictData(7L, change);
        var saved = ArgumentCaptor.forClass(UserDictDataEntity.class);
        verify(service).update(saved.capture(), anyWrapper());
        assertEquals(change.getExtraData(), saved.getValue().getExtraData());
        preset.setExtraData(saved.getValue().getExtraData());

        var personal = row(1L);
        personal.setId(8L);
        personal.setParentId(null);
        personal.setTemplateId(7L);
        personal.setExtraData("{\"keep\":7}");
        var parent = row(null);
        parent.setId(6L);
        parent.setSortOrder(40);
        parent.setParentId(null);
        when(cache.list(null, "exercise_type")).thenReturn(List.of(parent, preset));
        when(cache.list(1L, "exercise_type")).thenReturn(List.of(personal));
        assertEquals(
                "{\"keep\":7,\"measureInMinutes\":true}",
                service.listUserVisibleDictData(1L, "exercise_type").getFirst().getExtraData());
        personal.setExtraData("{\"measureInMinutes\":false}");
        for (int readonly : List.of(0, 1)) {
            preset.setIsReadonly(readonly);
            assertEquals(
                    personal.getExtraData(),
                    service.listUserVisibleDictData(1L, "exercise_type")
                            .getFirst()
                            .getExtraData());
            assertEquals(
                    change.getExtraData(),
                    service.listUserVisibleDictData(2L, "exercise_type")
                            .getFirst()
                            .getExtraData());
        }
    }

    @Test
    void readonlyExerciseMinutesArePersonalAndDoNotOverrideOtherPresetFields() {
        var preset = row(null);
        preset.setIsReadonly(1);
        preset.setIcon("yoga");
        preset.setExtraData("{\"keep\":7}");
        doReturn(preset).when(service).getById(7L);
        doReturn(null).when(service).getOne(anyWrapper());
        when(mapper.insertOverride(any())).thenReturn(1);
        var request = patch();
        request.setExtraData("{\"measureInMinutes\":true}");
        service.updateDictData(request, 1L);

        var saved = ArgumentCaptor.forClass(UserDictDataEntity.class);
        verify(mapper).insertOverride(saved.capture());
        var override = saved.getValue();
        assertNull(override.getIcon());
        assertNull(override.getIsEnabled());
        assertEquals(request.getExtraData(), override.getExtraData());
        var parent = row(null);
        parent.setId(6L);
        parent.setSortOrder(40);
        parent.setParentId(null);
        when(cache.list(null, "exercise_type")).thenReturn(List.of(parent, preset));
        when(cache.list(1L, "exercise_type")).thenReturn(List.of(override));
        var visible = service.listUserVisibleDictData(1L, "exercise_type").getFirst();
        assertEquals("yoga", visible.getIcon());
        assertEquals("{\"keep\":7,\"measureInMinutes\":true}", visible.getExtraData());
        assertEquals(
                "{\"keep\":7}",
                service.listUserVisibleDictData(2L, "exercise_type").getFirst().getExtraData());

        override.setId(8L);
        doReturn(override).when(service).getOne(anyWrapper());
        doReturn(true).when(service).update(any(UserDictDataEntity.class), anyWrapper());
        request.setExtraData("{\"measureInMinutes\":false}");
        service.updateDictData(request, 1L);
        verify(service).update(saved.capture(), anyWrapper());
        assertEquals(request.getExtraData(), saved.getValue().getExtraData());
    }

    @Test
    void readonlyExerciseAcceptsOnlyTheBooleanPreference() {
        var preset = row(null);
        preset.setIsReadonly(1);
        doReturn(preset).when(service).getById(7L);
        doReturn(null).when(service).getOne(anyWrapper());
        var request = patch();
        for (String invalid : List.of("{\"measureInMinutes\":1}", "{\"measureInMinutes\":true,\"other\":1}")) {
            request.setExtraData(invalid);
            assertThrows(IllegalArgumentException.class, () -> service.updateDictData(request, 1L));
        }
        preset.setDictType("device_type");
        request.setExtraData("{\"measureInMinutes\":true}");
        assertThrows(IllegalArgumentException.class, () -> service.updateDictData(request, 1L));
        verify(mapper, never()).insertOverride(any());
    }

    @Test
    void testUpdate_公共项按用户与预设加锁并写入覆盖() {
        doReturn(row(null)).when(service).getById(7L);
        doReturn(null).when(service).getOne(anyWrapper());
        when(mapper.insertOverride(any())).thenReturn(1);

        service.updateDictData(patch(), 1L);

        verify(locks).tryRun(eq(LOCK_KEY), any(Runnable.class));
        var saved = ArgumentCaptor.forClass(UserDictDataEntity.class);
        verify(mapper).insertOverride(saved.capture());
        assertEquals(30, saved.getValue().getSortOrder());
        assertEquals(1, saved.getValue().getIsDefault());
        assertEquals(Long.valueOf(1L), saved.getValue().getUserId());
        assertNull(saved.getValue().getIsEnabled());
        assertEquals("run", saved.getValue().getIcon());
        assertEquals(Long.valueOf(7L), saved.getValue().getTemplateId());
    }

    @Test
    void testUpdate_锁被占用时拒绝公共项写入() {
        doReturn(row(null)).when(service).getById(7L);
        when(mapper.lockCategory(7L)).thenAnswer(call -> service.getById(7L));
        when(locks.tryRun(anyString(), any(Runnable.class))).thenReturn(false);

        var error = assertThrows(ResponseStatusException.class, () -> service.updateDictData(patch(), 1L));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(mapper, never()).insertOverride(any());
        verify(service, never()).updateById(any(UserDictDataEntity.class));
        verifyNoInteractions(cache);
    }

    @Test
    void testUpdate_私有字典不进入覆盖锁() {
        doReturn(row(1L)).when(service).getById(7L);
        doReturn(true).when(service).update(any(UserDictDataEntity.class), anyWrapper());

        service.updateDictData(patch(), 1L);

        verify(locks, never()).tryRun(anyString(), any(Runnable.class));
    }

    @Test
    void testDelete_公共项在锁内首次隐藏() {
        doReturn(row(null)).when(service).getById(7L);
        doReturn(null).when(service).getOne(anyWrapper());
        when(mapper.insertOverride(any())).thenReturn(1);

        service.deleteDictData(7L, 1L);

        verify(locks).tryRun(eq(LOCK_KEY), any(Runnable.class));
        var saved = ArgumentCaptor.forClass(UserDictDataEntity.class);
        verify(mapper).insertOverride(saved.capture());
        assertEquals(30, saved.getValue().getSortOrder());
        assertEquals(1, saved.getValue().getIsDefault());
        assertEquals(0, saved.getValue().getIsEnabled().intValue());
        assertEquals(Long.valueOf(7L), saved.getValue().getTemplateId());
    }
}
