package top.aiolife.record.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.query.ReadRecordQuery;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.RecordImageService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;

/** 验证首页查询在数据库分页前限定归属、状态并排序。 */
class HomeCardQueryTest {
    @Test
    void 阅读首页查询限定活跃状态并优先在读且顺序稳定() {
        init(ReadRecordEntity.class);
        var service = spy(new ReadRecordServiceImpl(
                mock(IAttachmentService.class),
                mock(RecordImageService.class),
                TransactionOperations.withoutTransaction()));
        ReflectionTestUtils.setField(service, "works", mock(CreativeWorkService.class));
        doAnswer(invocation -> {
                    Page<ReadRecordEntity> page = invocation.getArgument(0);
                    Wrapper<ReadRecordEntity> wrapper = invocation.getArgument(1);
                    String sql = assertQuery(page, wrapper);
                    assertTrue(sql.endsWith("finish_date DESC NULLS LAST, create_time DESC NULLS LAST, id DESC"));
                    return page.setRecords(List.of());
                })
                .when(service)
                .page(any(), any());
        try (var identity = mockStatic(StpUtil.class)) {
            identity.when(StpUtil::getLoginIdAsLong).thenReturn(88L);
            var query = new ReadRecordQuery();
            query.setStatuses(List.of(ProgressStatusEnum.NOT_STARTED, ProgressStatusEnum.IN_PROGRESS));
            query.setInProgressFirst(true);
            query.setPage(3);
            query.setPageSize(20);
            service.pageList(query);
        }
    }

    @Test
    void 观影首页查询限定活跃状态并优先在看且顺序稳定() {
        init(MovieEntity.class);
        var service = spy(new MovieServiceImpl(
                mock(IAttachmentService.class),
                mock(RecordImageService.class),
                TransactionOperations.withoutTransaction()));
        ReflectionTestUtils.setField(service, "works", mock(CreativeWorkService.class));
        doAnswer(invocation -> {
                    Page<MovieEntity> page = invocation.getArgument(0);
                    Wrapper<MovieEntity> wrapper = invocation.getArgument(1);
                    String sql = assertQuery(page, wrapper);
                    assertTrue(sql.contains("CASE WHEN status = 'in_progress' THEN COALESCE("));
                    assertTrue(
                            sql.contains("SELECT MAX(t.date + t.end_minute * INTERVAL '1 minute') FROM time_record t"));
                    assertTrue(
                            sql.contains(
                                    "t.user_id = movie.user_id AND t.is_deleted = 0 AND t.relate_type = 2 AND t.relate_id = movie.id"));
                    assertTrue(sql.endsWith(
                            "start_date, create_time) WHEN status = 'completed' THEN finish_date END DESC NULLS LAST, "
                                    + "create_time DESC NULLS LAST, id DESC"));
                    return page.setRecords(List.of());
                })
                .when(service)
                .page(any(), any());
        try (var identity = mockStatic(StpUtil.class)) {
            identity.when(StpUtil::getLoginIdAsLong).thenReturn(88L);
            var query = new MovieQuery();
            query.setStatuses(List.of(ProgressStatusEnum.NOT_STARTED, ProgressStatusEnum.IN_PROGRESS));
            query.setInProgressFirst(true);
            query.setPage(3);
            query.setPageSize(20);
            service.pageList(query);
        }
    }

    @Test
    void 观影默认列表保持原有状态顺序并增加稳定ID兜底() {
        init(MovieEntity.class);
        var service = spy(new MovieServiceImpl(
                mock(IAttachmentService.class),
                mock(RecordImageService.class),
                TransactionOperations.withoutTransaction()));
        ReflectionTestUtils.setField(service, "works", mock(CreativeWorkService.class));
        doAnswer(invocation -> {
                    Page<MovieEntity> page = invocation.getArgument(0);
                    Wrapper<MovieEntity> wrapper = invocation.getArgument(1);
                    String sql = normalizedSql(wrapper);
                    assertTrue(sql.contains("CASE status WHEN 'not_started' THEN 1 WHEN 'in_progress' THEN 2"));
                    assertTrue(sql.endsWith("finish_date DESC NULLS LAST, create_time DESC NULLS LAST, id DESC"));
                    return page.setRecords(List.of());
                })
                .when(service)
                .page(any(), any());
        try (var identity = mockStatic(StpUtil.class)) {
            identity.when(StpUtil::getLoginIdAsLong).thenReturn(88L);
            service.pageList(new MovieQuery());
        }
    }

    private static String normalizedSql(Wrapper<?> wrapper) {
        return wrapper.getSqlSegment().strip().replaceAll("\\s+", " ");
    }

    private static String assertQuery(Page<?> page, Wrapper<?> wrapper) {
        assertEquals(3, page.getCurrent());
        assertEquals(20, page.getSize());
        String sql = normalizedSql(wrapper);
        assertTrue(sql.contains("user_id ="));
        assertTrue(sql.contains("status IN"));
        assertTrue(sql.contains("CASE status WHEN 'in_progress' THEN 1 WHEN 'not_started' THEN 2"));
        var values =
                ((AbstractWrapper<?, ?, ?>) wrapper).getParamNameValuePairs().values();
        assertTrue(values.contains(88L));
        assertTrue(values.contains(ProgressStatusEnum.IN_PROGRESS));
        assertTrue(values.contains(ProgressStatusEnum.NOT_STARTED));
        assertFalse(values.contains(ProgressStatusEnum.COMPLETED));
        assertFalse(values.contains(ProgressStatusEnum.ON_HOLD));
        return sql;
    }

    private static void init(Class<?> type) {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "home-card-query-test"), type);
    }
}
