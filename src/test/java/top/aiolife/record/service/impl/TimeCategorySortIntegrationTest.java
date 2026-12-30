package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.sql.Connection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import top.aiolife.core.mybatis.NumericBooleanTypeHandler;
import top.aiolife.record.mapper.ITimeTrackerCategoryMapper;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.TimeTrackerCategoryCache;
import top.aiolife.support.PostgresFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 使用真实事务、行锁和唯一约束，避免单连接测试掩盖跨用户阻塞。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TimeCategorySortIntegrationTest {
    private JdbcTemplate jdbc;
    private TransactionTemplate independent;
    private ITimeTrackerCategoryService service;
    private final Statements statements = new Statements();

    @Intercepts(
            @Signature(
                    type = StatementHandler.class,
                    method = "prepare",
                    args = {Connection.class, Integer.class}))
    static class Statements implements Interceptor {
        final AtomicInteger count = new AtomicInteger();

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            count.incrementAndGet();
            return invocation.proceed();
        }
    }

    @BeforeAll
    void setup() throws Exception {
        var source = PostgresFixture.create();
        jdbc = new JdbcTemplate(source);
        var config = new MybatisConfiguration();
        config.getTypeHandlerRegistry().register(NumericBooleanTypeHandler.class);
        config.addMapper(ITimeTrackerCategoryMapper.class);
        config.addInterceptor(statements);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setConfiguration(config);
        factory.setDataSource(source);
        var session = new SqlSessionTemplate(factory.getObject());
        var target = new TimeTrackerCategoryServiceImpl(new TimeTrackerCategoryCache(event -> {}));
        ReflectionTestUtils.setField(target, "baseMapper", session.getMapper(ITimeTrackerCategoryMapper.class));
        var manager = new DataSourceTransactionManager(source);
        independent = new TransactionTemplate(manager);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var advice = new TransactionInterceptor();
        advice.setTransactionManager(manager);
        advice.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var proxy = new ProxyFactory(target);
        proxy.addAdvice(advice);
        service = (ITimeTrackerCategoryService) proxy.getProxy();
    }

    private TimeTrackerCategoryEntity order(long id, int position) {
        var row = new TimeTrackerCategoryEntity();
        row.setId(id);
        row.setSortOrder(position);
        return row;
    }

    @Test
    void 二十个私有分类只需两条语句且其他用户能同时排序和改名() {
        jdbc.execute("""
                INSERT INTO time_tracker_category(id,user_id,name,sort_order)
                    SELECT i,101,'甲'||i,i*10 FROM generate_series(1,20) i;
                INSERT INTO time_tracker_category(id,user_id,name) VALUES (21,102,'乙');
                """);
        var changes = LongStream.rangeClosed(1, 20)
                .mapToObj(i -> order(i, (21 - (int) i) * 10))
                .toList();
        independent.executeWithoutResult(first -> {
            statements.count.set(0);
            service.reSortCategories(changes, 101L);
            assertEquals(2, statements.count.get());
            independent.executeWithoutResult(second -> {
                jdbc.execute("SET LOCAL lock_timeout='500ms'");
                service.reSortCategories(List.of(order(21, 10)), 102L);
                var update = new TimeTrackerCategoryEntity();
                update.setName("乙改名");
                service.updateCategory(21L, update, 102L);
            });
        });
        assertEquals(20, count("user_id=101 AND sort_order=(21-id)*10 AND update_user=101"));
        assertEquals(1, count("id=21 AND sort_order=10 AND name='乙改名'"));
        jdbc.update("UPDATE time_tracker_category SET update_user=NULL WHERE id=10");
        service.reSortCategories(List.of(order(10, 110), order(11, 0)), 101L);
        assertEquals(1, count("id=10 AND sort_order=110 AND update_user IS NULL"));
        assertEquals(1, count("id=11 AND sort_order=0 AND update_user=101"));
    }

    @Test
    void 混合排序只改本人排序且公共首次覆盖继承模板并保留零值() {
        jdbc.execute("""
                INSERT INTO time_tracker_category(id,user_id,name,sort_order,is_track_time,is_enabled) VALUES
                    (31,NULL,'模板一',15,1,1),(32,NULL,'模板二',25,0,1),(33,103,'本人',35,0,1);
                INSERT INTO time_tracker_category(id,user_id,template_id,name,parent_id,inherit_parent,is_enabled) VALUES
                    (34,103,32,'本人名称',33,0,0),(35,104,32,'他人名称',NULL,1,1);
                """);
        var shared = order(34, 20);
        shared.setTemplateId(32L);
        var privateRow = order(33, 10);
        privateRow.setTemplateId(33L);
        var changes = List.of(shared, privateRow, order(31, 0));
        statements.count.set(0);
        service.reSortCategories(changes, 103L);
        assertEquals(3, statements.count.get());
        assertEquals(
                1,
                count(
                        "user_id=103 AND template_id=31 AND sort_order=0 AND inherit_parent=1 "
                                + "AND name IS NULL AND is_track_time=1 AND is_enabled=1 AND create_user=103 AND update_user=103"));
        assertEquals(1, count("id=34 AND sort_order=20 AND name='本人名称' AND parent_id=33 AND is_enabled=0"));
        assertEquals(1, count("id=35 AND sort_order=0"));
        assertEquals(1, count("id=33 AND sort_order=10"));
        assertEquals(2, count("(id=31 AND sort_order=15) OR (id=32 AND sort_order=25)"));
        statements.count.set(0);
        service.reSortCategories(changes, 103L);
        assertEquals(1, statements.count.get());
    }

    @Test
    void 越权已删除覆盖行和不存在的分类均整批拒绝() {
        jdbc.execute("""
                INSERT INTO time_tracker_category(id,user_id,template_id,is_deleted) VALUES
                    (41,105,NULL,0),(42,106,NULL,0),(43,105,NULL,1),(44,NULL,NULL,0),(45,105,44,0)
                """);
        for (long invalid : List.of(42L, 43L, 45L, 46L)) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.reSortCategories(List.of(order(41, 99), order(invalid, 8)), 105L));
        }
        assertEquals(5, count("id BETWEEN 41 AND 45 AND sort_order=0"));
    }

    @Test
    void 新增覆盖失败回滚之前的排序更新() {
        jdbc.execute("""
                INSERT INTO time_tracker_category(id,user_id) VALUES (51,107),(52,NULL);
                ALTER TABLE time_tracker_category ADD CONSTRAINT fixture_reject_52 CHECK (template_id <> 52)
                """);
        try {
            assertThrows(
                    DataIntegrityViolationException.class,
                    () -> service.reSortCategories(List.of(order(51, 7), order(52, 8)), 107L));
            assertEquals(1, count("id=51 AND sort_order=0"));
        } finally {
            jdbc.execute("ALTER TABLE time_tracker_category DROP CONSTRAINT fixture_reject_52");
        }
    }

    @Test
    void 并发首次覆盖同一模板时后一批只更新排序() throws Exception {
        jdbc.update("INSERT INTO time_tracker_category(id,name) VALUES (61,'模板')");
        var submitted = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var pending = independent.execute(first -> {
                service.reSortCategories(List.of(order(61, 10)), 108L);
                jdbc.update("UPDATE time_tracker_category SET name='保留' WHERE user_id=108 AND template_id=61");
                var task = pool.submit(() -> independent.executeWithoutResult(second -> {
                    jdbc.execute("SET LOCAL lock_timeout='5s'");
                    submitted.countDown();
                    service.reSortCategories(List.of(order(61, 20)), 108L);
                }));
                try {
                    assertTrue(submitted.await(3, TimeUnit.SECONDS));
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                    while (!jdbc.queryForObject("""
                            SELECT EXISTS(SELECT 1 FROM pg_stat_activity
                                WHERE pg_backend_pid() = ANY(pg_blocking_pids(pid)))
                            """, Boolean.class)) {
                        assertTrue(System.nanoTime() < deadline, "未观察到并发排序等待行锁");
                        Thread.sleep(10);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(ex);
                }
                return task;
            });
            pending.get(6, TimeUnit.SECONDS);
        }
        assertEquals(1, count("user_id=108 AND template_id=61 AND is_deleted=0"));
        assertEquals(1, count("user_id=108 AND template_id=61 AND sort_order=20 AND name='保留'"));
    }

    private int count(String condition) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM time_tracker_category WHERE " + condition, Integer.class);
    }
}
