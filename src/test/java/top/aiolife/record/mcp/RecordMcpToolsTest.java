package top.aiolife.record.mcp;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import top.aiolife.record.mcp.req.TimeRecordDateRangeMcpReq;
import top.aiolife.record.mcp.req.TimeRecordSaveMcpReq;
import top.aiolife.record.mcp.vo.TimeTrackerCategoryMcpVO;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.req.ThoughtSaveReq;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.pojo.vo.TimeRecordDateRangeVO;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.ThoughtCreationService;
import top.aiolife.sso.service.SecondaryLockGuard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

/**
 * RecordMcpTools 单元测试
 * 不依赖数据库，通过 mock 依赖服务 模拟依赖组件的行为
 */
class RecordMcpToolsTest {

    private RecordMcpTools recordMcpTools;

    private boolean thoughtSaved = false;
    private TimeRecordReq savedTimeRecord = null;
    private StpLogic originalStpLogic;

    @BeforeEach
    void setUp() {
        originalStpLogic = StpUtil.getStpLogic();
        StpUtil.setStpLogic(new StpLogic("login") {
            @Override
            public long getLoginIdAsLong() {
                return 1L;
            }

            @Override
            public Object getLoginIdDefaultNull() {
                return 1L;
            }

            @Override
            public void checkLogin() {
                // 单元测试固定为用户 1 已登录
            }
        });

        thoughtSaved = false;
        savedTimeRecord = null;

        var timeRecordService = mock(ITimeRecordService.class);
        when(timeRecordService.queryByDateRangeForAI(anyLong(), any(), any())).thenAnswer(call -> {
            TimeRecordDateRangeVO vo = new TimeRecordDateRangeVO();
            vo.setId("1");
            return Collections.singletonList(vo);
        });
        when(timeRecordService.findLatestEndMinute(anyLong(), any())).thenReturn(60);
        when(timeRecordService.saveTimeRecord(anyLong(), any())).thenAnswer(call -> {
            savedTimeRecord = call.getArgument(1);
            return "2099999999999999999";
        });

        var thoughtCreationService = mock(ThoughtCreationService.class);
        doAnswer(call -> {
                    thoughtSaved = true;
                    return null;
                })
                .when(thoughtCreationService)
                .create(anyLong(), any(ThoughtSaveReq.class));

        var timeTrackerCategoryService = mock(ITimeTrackerCategoryService.class);
        when(timeTrackerCategoryService.listUserVisibleCategories(anyLong())).thenAnswer(call -> {
            TimeTrackerCategoryEntity category = new TimeTrackerCategoryEntity();
            category.setId(1L);
            category.setName("Category1");
            return Collections.singletonList(category);
        });

        recordMcpTools = new RecordMcpTools(
                thoughtCreationService, timeRecordService, timeTrackerCategoryService, mock(SecondaryLockGuard.class));
    }

    @AfterEach
    void tearDown() {
        StpUtil.setStpLogic(originalStpLogic);
    }

    @Test
    void testTimeRecordQueryByDateRange() {
        // 测试按日期范围查询时间记录
        TimeRecordDateRangeMcpReq req = new TimeRecordDateRangeMcpReq();
        List<TimeRecordDateRangeVO> result = recordMcpTools.time_record_queryByDateRange(req);

        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("1", result.get(0).getId());
    }

    @Test
    void testTimeRecordSave() {
        LocalDate today = LocalDate.of(2026, 11, 18);
        LocalTime now = LocalTime.of(2, 30);
        TimeRecordSaveMcpReq req = new TimeRecordSaveMcpReq();
        req.setDate(today);

        try (var dates = mockStatic(LocalDate.class, CALLS_REAL_METHODS);
                var times = mockStatic(LocalTime.class, CALLS_REAL_METHODS)) {
            dates.when(LocalDate::now).thenReturn(today);
            times.when(LocalTime::now).thenReturn(now);
            String result = recordMcpTools.time_record_save(req);
            assertTrue(result.contains("保存成功"));
        }

        assertNotNull(savedTimeRecord);
        assertEquals(today, savedTimeRecord.getDate());
        assertEquals(61, savedTimeRecord.getStartMinute());
        assertEquals(150, savedTimeRecord.getEndMinute());
    }

    @Test
    void historicalTimeRequiresExplicitEndpointsAndPreservesInclusiveMinutes() {
        var request = new TimeRecordSaveMcpReq();
        request.setDate(LocalDate.of(2026, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> recordMcpTools.time_record_save(request));
        request.setStartMinute(600);
        assertThrows(IllegalArgumentException.class, () -> recordMcpTools.time_record_save(request));
        request.setEndMinute(659);
        recordMcpTools.time_record_save(request);
        assertEquals(600, savedTimeRecord.getStartMinute());
        assertEquals(659, savedTimeRecord.getEndMinute());
        assertEquals(LocalDate.of(2026, 1, 1), savedTimeRecord.getDate());
        request.setEndMinute(599);
        assertThrows(IllegalArgumentException.class, () -> recordMcpTools.time_record_save(request));
    }

    @Test
    void testThoughtSave() {
        // 测试保存想法
        ThoughtSaveReq req = new ThoughtSaveReq();
        boolean result = recordMcpTools.thought_save(req);

        assertTrue(result);
        assertTrue(thoughtSaved);
    }

    @Test
    void testTimeTrackerCategoryList() {
        // 测试查询时间分类列表
        List<TimeTrackerCategoryMcpVO> result = recordMcpTools.time_tracker_category_list();

        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getId());
        assertEquals("Category1", result.get(0).getName());
    }
}
