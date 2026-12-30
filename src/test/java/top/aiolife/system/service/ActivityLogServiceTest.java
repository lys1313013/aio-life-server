package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.io.StringWriter;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.LongStream;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import top.aiolife.system.mapper.ActivityLogMapper;
import top.aiolife.system.pojo.entity.ActivityLogEntity;
import top.aiolife.system.pojo.query.ActivityLogQuery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static top.aiolife.support.MockMatchers.anyPage;

class ActivityLogServiceTest {
    private final ActivityLogMapper mapper = mock(ActivityLogMapper.class);
    private final ActivityLogService service = new ActivityLogService(mapper);

    @BeforeEach
    void init() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "test"), ActivityLogEntity.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void list_结束日期包含整天且账号通配符按字面值过滤() {
        var query = new ActivityLogQuery();
        query.setStartDate(LocalDate.of(2026, 9, 15));
        query.setEndDate(LocalDate.of(2026, 9, 22));
        query.setUsername("a_%");
        when(mapper.selectPage(anyPage(), any())).thenAnswer(inv -> {
            LambdaQueryWrapper<ActivityLogEntity> wrapper = inv.getArgument(1);
            String sql = wrapper.getSqlSegment();
            assertTrue(sql.contains("create_time >="));
            assertTrue(sql.contains("create_time <"));
            assertTrue(sql.contains("ORDER BY create_time DESC,id DESC"));
            var values = wrapper.getParamNameValuePairs().values();
            assertTrue(values.contains(LocalDate.of(2026, 9, 23).atStartOfDay()));
            assertTrue(values.contains("%a\\_\\%%"));
            return new Page<ActivityLogEntity>().setRecords(List.of()).setTotal(0);
        });
        assertEquals(0L, service.list("ACCESS", query).getTotal());
    }

    @Test
    void query_拒绝日期倒置和无界分页() {
        var query = new ActivityLogQuery();
        query.setPageSize(10000);
        assertThrows(IllegalArgumentException.class, () -> service.list("ACCESS", query));
        query.setPageSize(20);
        query.setStartDate(LocalDate.of(2026, 9, 22));
        query.setEndDate(LocalDate.of(2026, 9, 21));
        assertThrows(IllegalArgumentException.class, () -> service.list("ACCESS", query));
        verifyNoInteractions(mapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void export_跨批次全部导出且防公式注入() throws Exception {
        var first = LongStream.rangeClosed(2, 1001).mapToObj(i -> row(1003 - i)).toList();
        when(mapper.operationMaxId(any())).thenReturn(1001L);
        when(mapper.exportOperations(any(), eq(1001L), any())).thenReturn(first, List.of(row(1)), List.of());
        var writer = new StringWriter();
        service.export("OPERATION", new ActivityLogQuery(), writer);
        String csv = writer.toString();
        assertTrue(csv.startsWith("\ufeff序号,用户ID,用户名"));
        assertEquals(1002, csv.lines().count());
        assertTrue(csv.contains("\"'=SUM(1,2)\""));
        assertTrue(csv.contains("1001,"));
        verify(mapper, times(3)).exportOperations(any(), eq(1001L), any());
        verify(mapper).exportOperations(any(), eq(1001L), eq(2L));
        verify(mapper).exportOperations(any(), eq(1001L), eq(1L));
    }

    @Test
    void export_空数据仅导出表头() throws Exception {
        when(mapper.selectList(any())).thenReturn(List.of());
        var writer = new StringWriter();
        service.export("ACCESS", new ActivityLogQuery(), writer);
        assertTrue(writer.toString().contains("登录方式"));
        assertEquals(1, writer.toString().lines().count());
        assertEquals("\"a\"\"b,c\"", ActivityLogService.csv("a\"b,c"));
        assertEquals("\"'  =1\"", ActivityLogService.csv("  =1"));
    }

    private ActivityLogEntity row(long id) {
        var row = new ActivityLogEntity();
        row.setId(id);
        row.setUsername("=SUM(1,2)");
        row.setSuccess(true);
        row.setCreateTime(LocalDate.of(2026, 9, 22).atStartOfDay());
        return row;
    }
}
