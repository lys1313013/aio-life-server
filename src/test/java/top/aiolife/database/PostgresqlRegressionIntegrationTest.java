package top.aiolife.database;

import cn.dev33.satoken.stp.StpUtil;
import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.bankcard.mapper.BankCardCoverTemplateMapper;
import top.aiolife.bankcard.mapper.BankCardDictionaryMapper;
import top.aiolife.bankcard.mapper.BankCardFileMapper;
import top.aiolife.bankcard.mapper.BankCardMapper;
import top.aiolife.bankcard.mapper.BankCardTagMapper;
import top.aiolife.bankcard.mapper.BankCardTagRelMapper;
import top.aiolife.bankcard.pojo.req.BankCardReq;
import top.aiolife.bankcard.service.BankCardCoverTemplateService;
import top.aiolife.bankcard.service.BankCardCrypto;
import top.aiolife.bankcard.service.BankCardDictionaryGuard;
import top.aiolife.bankcard.service.BankCardService;
import top.aiolife.config.JsonConfig;
import top.aiolife.config.MybatisPlusConfig;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.mybatis.NumericBooleanTypeHandler;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.api.DeviceController;
import top.aiolife.record.api.ExpController;
import top.aiolife.record.api.IncomeController;
import top.aiolife.record.api.MemoController;
import top.aiolife.record.api.MilestoneController;
import top.aiolife.record.client.ThirdPartyAccountVerificationClient;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.enums.DeviceSort;
import top.aiolife.record.enums.LedgerSort;
import top.aiolife.record.mapper.AttachmentBusinessMapper;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.mapper.IBVideoMapper;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.mapper.IExerciseRecordMapper;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.record.mapper.IGoalMapper;
import top.aiolife.record.mapper.IHonorRecordMapper;
import top.aiolife.record.mapper.IIncomeMapper;
import top.aiolife.record.mapper.IMemoMapper;
import top.aiolife.record.mapper.IMilestoneMapper;
import top.aiolife.record.mapper.ITaskMapper;
import top.aiolife.record.mapper.ITaskProjectMapper;
import top.aiolife.record.mapper.ITaskStepMapper;
import top.aiolife.record.mapper.IThoughtMapper;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.mapper.ITimeTrackerCategoryMapper;
import top.aiolife.record.mapper.ImageImportTaskMapper;
import top.aiolife.record.mapper.RecordImageMapper;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.pojo.entity.BVideoEntity;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.entity.HonorRecordEntity;
import top.aiolife.record.pojo.entity.MilestoneEntity;
import top.aiolife.record.pojo.entity.TaskEntity;
import top.aiolife.record.pojo.entity.ThoughtEntity;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.query.DeviceQuery;
import top.aiolife.record.pojo.query.ExpenseQuery;
import top.aiolife.record.pojo.query.IncomeQuery;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.req.ExpenseUpdateReq;
import top.aiolife.record.pojo.req.IncomeUpdateReq;
import top.aiolife.record.pojo.req.MemoUpdateReq;
import top.aiolife.record.pojo.req.MilestoneCreateReq;
import top.aiolife.record.pojo.req.MilestoneUpdateReq;
import top.aiolife.record.pojo.req.TaskDeleteReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.service.DeviceExpenseService;
import top.aiolife.record.service.ExpenseTagService;
import top.aiolife.record.service.IMailService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.TimeTrackerCategoryCache;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.impl.AttachmentServiceImpl;
import top.aiolife.record.service.impl.DeviceServiceImpl;
import top.aiolife.record.service.impl.ExerciseRecordServiceImpl;
import top.aiolife.record.service.impl.MilestoneServicesImpl;
import top.aiolife.record.service.impl.TaskServiceImpl;
import top.aiolife.record.service.impl.ThoughtServiceImpl;
import top.aiolife.record.service.impl.TimeRecordServiceImpl;
import top.aiolife.record.service.impl.TimeTrackerCategoryServiceImpl;
import top.aiolife.record.service.impl.UserThirdPartyAccountServiceImpl;
import top.aiolife.record.service.impl.WereadServiceImpl;
import top.aiolife.record.weread.WereadClient;
import top.aiolife.record.weread.WereadReadCache;
import top.aiolife.scheduling.mapper.ScheduledJobMapper;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;
import top.aiolife.sso.mapper.ApiKeyMapper;
import top.aiolife.sso.mapper.LoginLogMapper;
import top.aiolife.sso.mapper.MessageMapper;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.req.UpdateUserReq;
import top.aiolife.sso.service.AuthAttemptStore;
import top.aiolife.sso.service.LoginSessionService;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.service.UserAvatarFileService;
import top.aiolife.sso.service.UserProfileCache;
import top.aiolife.sso.service.UsernameChangeService;
import top.aiolife.sso.service.impl.MessageServiceImpl;
import top.aiolife.sso.service.impl.UserServiceImpl;
import top.aiolife.support.CurrentSchema;
import top.aiolife.support.RedisReadFixture;
import top.aiolife.wardrobe.api.WardrobeController;
import top.aiolife.wardrobe.mapper.WardrobeCategoryMapper;
import top.aiolife.wardrobe.service.IWardrobeCategoryService;
import top.aiolife.wardrobe.service.impl.WardrobeItemServiceImpl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.anyMap;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 自建 PostgreSQL 18、生产 DDL、真实 Mapper 与分页插件；不读取本机/业务库连接。 */
@Tag("integration")
class PostgresqlRegressionIntegrationTest {
    private static final GenericContainer<?> POSTGRES = new GenericContainer<>("postgres:18-alpine")
            .withEnv("POSTGRES_PASSWORD", "isolated-regression")
            .withEnv("POSTGRES_DB", "fixture")
            .withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))
            .withStartupTimeout(Duration.ofMinutes(2));
    private static final LocalDateTime OLD_TIME = LocalDateTime.of(2000, 1, 1, 0, 0);
    private static JdbcTemplate jdbc;
    private static SqlSessionTemplate session;
    private static DataSourceTransactionManager transactions;
    private TransactionStatus transaction;

    @BeforeAll
    static void 数据库初始化() throws Exception {
        POSTGRES.start();
        var source = new PGSimpleDataSource();
        source.setURL("jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432)
                + "/fixture?stringtype=unspecified");
        source.setUser("postgres");
        source.setPassword("isolated-regression");
        jdbc = new JdbcTemplate(source);
        CurrentSchema.initializePostgresFixture(jdbc);
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.getTypeHandlerRegistry().register(NumericBooleanTypeHandler.class);
        for (var mapper : List.of(
                BankCardFileMapper.class,
                BankCardMapper.class,
                BankCardDictionaryMapper.class,
                BankCardTagMapper.class,
                BankCardTagRelMapper.class,
                BankCardCoverTemplateMapper.class,
                UserThirdPartyAccountMapper.class,
                UserMapper.class,
                IDeviceMapper.class,
                IIncomeMapper.class,
                IExpenseMapper.class,
                IMemoMapper.class,
                IMilestoneMapper.class,
                IGoalMapper.class,
                IHonorRecordMapper.class,
                ITaskMapper.class,
                IExerciseRecordMapper.class,
                ITimeRecordMapper.class,
                IThoughtMapper.class,
                top.aiolife.system.mapper.StorageObjectMapper.class,
                IBVideoMapper.class,
                IAttachmentMapper.class,
                RecordImageMapper.class,
                ImageImportTaskMapper.class,
                ITimeTrackerCategoryMapper.class,
                ScheduledJobMapper.class,
                MessageMapper.class,
                AttachmentBusinessMapper.class,
                ITaskProjectMapper.class,
                ITaskStepMapper.class)) {
            configuration.addMapper(mapper);
        }
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        factory.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
        factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources("classpath*:mapper/*.xml"));
        session = new SqlSessionTemplate(factory.getObject());
        transactions = new DataSourceTransactionManager(source);
    }

    @BeforeEach
    void 开启隔离事务() {
        transaction = transactions.getTransaction(new DefaultTransactionDefinition());
        jdbc.update(
                "INSERT INTO sys_user(id,username,nickname,update_time) VALUES (42,'fixture','before',?)", OLD_TIME);
    }

    @AfterEach
    void 回滚夹具() {
        transactions.rollback(transaction);
    }

    @AfterAll
    static void 清理数据库() {
        POSTGRES.stop();
    }

    private <T> T mapper(Class<T> type) {
        return session.getMapper(type);
    }

    @Test
    void 会话摘要和历史按用户隔离并支持整段已读及删除() {
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES (43,'peer','好友')");
        jdbc.update("""
                INSERT INTO message(id,sender_id,receiver_id,type,title,content,is_read) VALUES
                (101,43,42,1,'私信','收到的消息',0),
                (102,42,43,1,'私信','发出的消息',0),
                (103,NULL,42,0,'系统','系统通知',0),
                (104,43,44,1,'私信','其他会话',0)
                """);
        var service = new MessageServiceImpl(mock(MinioUtil.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(MessageMapper.class));
        var summaries = service.conversations(42L, 1, 2, false, null);
        assertNull(summaries.getTotal());
        assertEquals(
                List.of("system", "43"),
                summaries.getItems().stream().map(item -> item.getUserId()).toList());
        assertEquals("好友", summaries.getItems().get(1).getUsername());
        assertEquals("发出的消息", summaries.getItems().get(1).getLastMessage());
        assertEquals(1, summaries.getItems().get(1).getUnreadCount());

        assertEquals(
                102L, service.conversation(42, 43L, null, null, 1).getFirst().getId());
        assertEquals(
                101L, service.conversation(42, 43L, 102L, null, 1).getFirst().getId());
        assertEquals(
                103L, service.conversation(42, null, null, null, 1).getFirst().getId());
        service.markConversationRead(42, 43L, null);
        assertEquals(1, jdbc.queryForObject("SELECT is_read FROM message WHERE id=101", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT is_read FROM message WHERE id=102", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT is_read FROM message WHERE id=103", Integer.class));
        service.deleteConversation(42, 43L);
        assertTrue(service.conversation(42, 43L, null, null, 2).isEmpty());
        assertEquals(
                List.of("system"),
                service.conversations(42L, 1, 10, false, null).getItems().stream()
                        .map(item -> item.getUserId())
                        .toList());
        assertEquals(1L, service.pageForUser(42, null, 1, 10).getTotal());
        assertTrue(service.listByUserId(42L, true).isEmpty());
        assertEquals(
                List.of(102L, 101L),
                service.conversation(43, 42L, null, null, 10).stream()
                        .map(item -> item.getId())
                        .toList());
        assertEquals(1L, service.getUnreadCount(43L));
        assertEquals(
                1,
                service.conversations(43L, 1, 10, false, null).getItems().stream()
                        .filter(item -> "42".equals(item.getUserId()))
                        .findFirst()
                        .orElseThrow()
                        .getUnreadCount());
        service.markAsRead(102L, 43L);
        assertEquals(0L, service.getUnreadCount(43L));
        assertTrue(service.conversation(42, 43L, null, null, 2).isEmpty());
        jdbc.update("INSERT INTO message(id,sender_id,receiver_id,type,title) VALUES (105,43,42,1,'新消息')");
        assertEquals(
                List.of(105L),
                service.conversation(42, 43L, null, null, 10).stream()
                        .map(item -> item.getId())
                        .toList());
        assertTrue(service.conversation(42, 43L, 105L, null, 10).isEmpty());
        service.deleteConversation(43, 42L);
        assertEquals(
                2,
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM message WHERE id IN (101,102) AND is_deleted=1", Integer.class));
        assertEquals(
                105L, service.conversation(42, 43L, null, null, 10).getFirst().getId());
        assertEquals(0, jdbc.queryForObject("SELECT is_deleted FROM message WHERE id=104", Integer.class));
    }

    @Test
    void 会话筛选先于分页且游标与已读上界不跨越新消息() {
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES (43,'peer','Alice_%'), (44,'other','Alicexy')");
        jdbc.update("""
                INSERT INTO message(id,sender_id,receiver_id,type,title,content,is_read) VALUES
                (201,43,42,1,'Chat Message','第一条',0),
                (202,42,43,1,'Chat Message','第二条',0),
                (203,43,42,1,'Chat Message','并发到达',0),
                (204,42,42,1,'Chat Message','自己',1),
                (205,44,42,1,'Chat Message','已读',1),
                (206,NULL,42,0,'维护提醒','今晚维护',0),
                (207,44,43,1,'Chat Message','无关',0)
                """);
        var service = new MessageServiceImpl(mock(MinioUtil.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(MessageMapper.class));
        var system = service.conversations(42, 1, 1, true, "系统").getItems().getFirst();
        assertEquals("system", system.getUserId());
        assertEquals("维护提醒 · 今晚维护", system.getLastMessage());
        var matches = service.conversations(42, 1, 5, false, " ALICE_% ").getItems();
        assertEquals(1, matches.size());
        assertEquals("43", matches.getFirst().getUserId());
        assertEquals(203L, matches.getFirst().getLastMessageId());
        assertEquals(2, matches.getFirst().getUnreadCount());
        assertEquals(
                "43",
                service.conversations(42, 2, 1, true, null)
                        .getItems()
                        .getFirst()
                        .getUserId());
        assertTrue(service.conversations(42, 1, 5, true, "44").getItems().isEmpty());
        assertEquals(1, service.conversation(42, 42L, null, null, 10).size());
        var history = service.conversation(42, 43L, 203L, null, 2);
        assertEquals(
                List.of(202L, 201L), history.stream().map(row -> row.getId()).toList());
        assertEquals("第二条", history.getFirst().getContent());
        assertFalse(history.getFirst().getIsRead());
        assertEquals(
                List.of(202L, 203L),
                service.conversation(42, 43L, null, 201L, 10).stream()
                        .map(row -> row.getId())
                        .toList());
        assertEquals(
                202L, service.conversation(42, 43L, null, 201L, 1).getFirst().getId());
        assertTrue(service.conversation(42, 43L, null, 203L, 2).isEmpty());
        assertEquals(
                206L, service.conversation(42, null, null, 205L, 1).getFirst().getId());
        assertThrows(IllegalArgumentException.class, () -> service.conversation(42, 43L, 203L, 201L, 1));
        service.markConversationRead(42, 43L, 202L);
        assertTrue(service.conversation(42, 43L, 202L, null, 1).getFirst().getIsRead());
        assertFalse(service.conversation(42, 43L, null, null, 1).getFirst().getIsRead());
        assertEquals(
                1,
                service.conversations(42, 1, 5, true, "43")
                        .getItems()
                        .getFirst()
                        .getUnreadCount());
        assertEquals(2L, service.getUnreadCount(43L)); // 202 和 207 均未被 42 的已读操作影响。
    }

    @Test
    void 单条删除只影响本人且已读操作忽略已隐藏的消息() {
        jdbc.update("""
                INSERT INTO message(id,sender_id,receiver_id,type,title,content) VALUES
                (111,42,43,1,'私信','上一条'),(112,43,42,1,'私信','最新一条')
                """);
        var service = new MessageServiceImpl(mock(MinioUtil.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(MessageMapper.class));
        service.deleteMessage(112L, 44L);
        assertEquals(1L, service.getUnreadCount(42L));
        service.deleteMessage(112L, 42L);
        service.deleteMessage(112L, 42L);
        var summary = service.conversations(42L, 1, 10, false, null).getItems().getFirst();
        assertEquals("上一条", summary.getLastMessage());
        assertEquals(0, summary.getUnreadCount());
        assertEquals(0L, service.getUnreadCount(42L));
        assertTrue(service.listByUserId(42L, false).isEmpty());
        assertEquals(
                List.of(111L),
                service.listByUserId(42L, null).stream()
                        .map(item -> item.getId())
                        .toList());
        assertEquals(2L, service.pageForUser(43, null, 1, 10).getTotal());
        assertEquals(2L, service.adminPage(1, 10, 42L).getTotal());
        service.markAsRead(112L, 42L);
        service.markConversationRead(42, 43L, null);
        service.markAllAsRead(42L);
        assertFalse(service.conversation(43, 42L, null, null, 2).getFirst().getIsRead());
        service.deleteMessage(112L, 43L);
        assertEquals(1, jdbc.queryForObject("SELECT is_deleted FROM message WHERE id=112", Integer.class));
        service.adminDelete(111L);
        assertTrue(service.listByUserId(42L, null).isEmpty());
        assertTrue(service.listByUserId(43L, null).isEmpty());
    }

    @Test
    void 双方并发删除同一消息保留各自标志并完成全局软删() throws Exception {
        var service = new MessageServiceImpl(mock(MinioUtil.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(MessageMapper.class));
        var tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status ->
                jdbc.update("INSERT INTO message(id,sender_id,receiver_id,type,title) VALUES (119,42,43,1,'并发删除')"));
        try {
            assertEquals(
                    List.of(true, true),
                    race(tx, () -> service.deleteMessage(119L, 42L), () -> service.deleteConversation(43, 42L)));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM message WHERE id=119
                    AND sender_hidden=1 AND receiver_hidden=1 AND is_deleted=1
                    """, Integer.class));
        } finally {
            tx.executeWithoutResult(status -> jdbc.update("DELETE FROM message WHERE id=119"));
        }
    }

    @Test
    void 自发消息和系统通知删除后不再可见且周报不补发() {
        jdbc.update("""
                INSERT INTO message(id,sender_id,receiver_id,type,title,weekly_start,weekly_snapshot) VALUES
                (121,42,42,1,'自己',NULL,NULL),(122,NULL,42,0,'周报','2026-12-28','{}'),
                (123,NULL,43,0,'他人通知',NULL,NULL)
                """);
        var messages = mapper(MessageMapper.class);
        var service = new MessageServiceImpl(mock(MinioUtil.class));
        ReflectionTestUtils.setField(service, "baseMapper", messages);
        service.deleteMessage(121L, 42L);
        assertEquals(1L, service.getUnreadCount(42L));
        assertEquals(1, messages.weeklySnapshots(42L, List.of(122L)).size());
        service.deleteConversation(42, null);
        assertTrue(messages.weeklySnapshots(42L, List.of(122L)).isEmpty());
        assertFalse(messages.weeklyRecipients(41L, LocalDate.of(2026, 12, 28)).contains(42L));
        assertTrue(service.conversations(42L, 1, 10, false, null).getItems().isEmpty());
        assertEquals(0L, service.adminPage(1, 10, 42L).getTotal());
        assertEquals(1L, service.getUnreadCount(43L));
    }

    @Test
    void 已绑定回复的附件只允许活跃反馈的参与者和管理员读取() {
        jdbc.update("INSERT INTO feedback(id,user_id,title,content,feedback_type) VALUES (71,42,'反馈','说明','BUG')");
        jdbc.update(
                "INSERT INTO feedback_comment(id,feedback_id,user_id,role_type,content) VALUES (72,71,43,'ADMIN','回复')");
        var bindings = mapper(AttachmentBusinessMapper.class);
        assertEquals(1, bindings.countReadableFeedbackComment(72, 43, 42, false));
        assertEquals(1, bindings.countReadableFeedbackComment(72, 43, 43, false));
        assertEquals(1, bindings.countReadableFeedbackComment(72, 43, 45, true));
        assertEquals(0, bindings.countReadableFeedbackComment(72, 43, 44, false));
        assertEquals(0, bindings.countReadableFeedbackComment(72, 44, 42, false));
        jdbc.update("UPDATE feedback SET is_deleted=1 WHERE id=71");
        assertEquals(0, bindings.countReadableFeedbackComment(72, 43, 42, false));
    }

    @Test
    void 删项目和移入并发时任务不能残留在已删除项目() throws Exception {
        var service = taskService();
        var move = new TaskUpdateReq();
        move.setTitle("整理资料");
        move.setPriority(0);
        move.setIsStarred(0);
        move.setStatus(0);
        move.setSteps(List.of());
        move.setVersion(0);
        move.setProjectId(801L);
        var delete = new TaskDeleteReq();
        delete.setVersion(0);
        var tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> {
            jdbc.update("INSERT INTO task_project(id,user_id,name,icon,color) VALUES (801,81,'项目','plane','#123456')");
            jdbc.update("INSERT INTO task(id,user_id,title) VALUES (802,81,'独立任务')");
        });
        try {
            var result =
                    race(tx, () -> service.deleteProject(81L, 801L, delete), () -> service.update(81L, 802L, move));
            assertTrue(result.getFirst());
            assertEquals(
                    0,
                    jdbc.queryForObject(
                            "SELECT COUNT(*) FROM task_project WHERE id=801 AND is_deleted=0", Integer.class));
            var row = service.get(81L, 802L);
            assertNull(row.getProjectId());
            assertEquals(result.getLast() ? 2 : 0, row.getVersion());
        } finally {
            tx.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM task WHERE id=802");
                jdbc.update("DELETE FROM task_project WHERE id=801");
            });
        }
    }

    @Test
    void 删任务和勾选步骤并发只允许一个版本提交() throws Exception {
        var service = taskService();
        var delete = new TaskDeleteReq();
        delete.setVersion(0);
        var check = new TaskStateReq();
        check.setVersion(0);
        check.setStepId(812L);
        check.setIsCompleted(1);
        var tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> {
            jdbc.update("INSERT INTO task(id,user_id,title) VALUES (811,81,'独立任务')");
            jdbc.update("INSERT INTO task_step(id,user_id,task_id,title) VALUES (812,81,811,'步骤')");
        });
        try {
            var result = race(tx, () -> service.delete(81L, 811L, delete), () -> service.state(81L, 811L, check));
            assertNotEquals(result.getFirst(), result.getLast());
            int deleted = result.getFirst() ? 1 : 0;
            assertEquals(deleted, jdbc.queryForObject("SELECT is_deleted FROM task WHERE id=811", Integer.class));
            assertEquals(deleted, jdbc.queryForObject("SELECT is_deleted FROM task_step WHERE id=812", Integer.class));
            assertEquals(
                    1 - deleted, jdbc.queryForObject("SELECT is_completed FROM task_step WHERE id=812", Integer.class));
        } finally {
            tx.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM task_step WHERE id=812");
                jdbc.update("DELETE FROM task WHERE id=811");
            });
        }
    }

    private TaskServiceImpl taskService() {
        return new TaskServiceImpl(
                mapper(ITaskMapper.class), mapper(ITaskProjectMapper.class), mapper(ITaskStepMapper.class));
    }

    private List<Boolean> race(TransactionTemplate tx, Runnable first, Runnable second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var results = List.of(first, second).stream()
                    .map(action -> workers.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        try {
                            tx.executeWithoutResult(status -> action.run());
                            return true;
                        } catch (ApiException expected) {
                            assertTrue(expected.getMessage().contains("重新加载"), expected::getMessage);
                            return false;
                        }
                    }))
                    .toList();
            return List.of(
                    results.getFirst().get(15, TimeUnit.SECONDS),
                    results.getLast().get(15, TimeUnit.SECONDS));
        }
    }

    @Test
    void 任务卡片只读取本人项目及本人步骤() {
        jdbc.update("INSERT INTO task_project(id,user_id,name,icon,color) VALUES (91,43,'他人项目','plane','#000000')");
        jdbc.update("INSERT INTO task(id,user_id,title,project_id) VALUES (101,42,'本人任务',91),(102,43,'他人任务',91)");
        jdbc.update("""
                INSERT INTO task_step(id,task_id,user_id,title)
                VALUES (601,101,42,'本人步骤'),(602,102,42,'其他任务'),(603,101,43,'其他用户')
                """);
        var service = taskService();
        var rows = service.tasks(42L, new TaskPageQuery()).getItems();
        assertEquals(1, rows.size());
        assertNull(rows.getFirst().getProjectName());
        assertEquals(
                List.of(601L),
                rows.getFirst().getSteps().stream().map(row -> row.getId()).toList());
    }

    @Test
    void 里程碑日期读写更新与清空保持DATE映射() {
        var service = new MilestoneServicesImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper(IMilestoneMapper.class));
        var controller = new MilestoneController(service);
        var request = new MilestoneCreateReq();
        request.setTitle("模拟里程碑");
        request.setDate(LocalDate.of(2024, 2, 29));
        request.setEndDate(LocalDate.of(2024, 3, 1));
        var created = controller.createMilestone("42", request).getData();
        var id = created.getId();
        assertEquals(
                request.getDate(), mapper(IMilestoneMapper.class).selectById(id).getDate());
        assertEquals(
                request.getEndDate(),
                controller.queryMilestone("42").getData().getFirst().getEndDate());

        var update = new MilestoneUpdateReq();
        update.setId(id);
        update.setDate(LocalDate.of(2024, 2, 28));
        controller.updateMilestone("42", update);
        assertEquals(
                request.getEndDate(),
                mapper(IMilestoneMapper.class).selectById(id).getEndDate());

        update.setEndDate(LocalDate.of(2024, 3, 2));
        controller.updateMilestone("42", update);
        assertEquals(
                update.getEndDate(),
                mapper(IMilestoneMapper.class).selectById(id).getEndDate());

        update.setEndDate(null);
        controller.updateMilestone("42", update);
        var saved = mapper(IMilestoneMapper.class).selectById(id);
        assertEquals(update.getDate(), saved.getDate());
        assertNull(saved.getEndDate());
        assertNull(jdbc.queryForObject("SELECT end_date FROM milestone WHERE id=?", LocalDate.class, id));
    }

    @Test
    void 标签按jsonb字符串数组在实体与列间往返() {
        var goal = new GoalEntity();
        goal.setUserId(42L);
        goal.setTitle("标签目标");
        goal.setTags(List.of("旅行", "年度"));
        mapper(IGoalMapper.class).insert(goal);
        assertJsonbTags(
                "goal",
                goal.getId(),
                List.of("旅行", "年度"),
                mapper(IGoalMapper.class).selectById(goal.getId()).getTags());
        var goalPatch = new GoalEntity();
        goalPatch.setId(goal.getId());
        goalPatch.setTags(List.of("年度"));
        mapper(IGoalMapper.class).updateById(goalPatch);
        assertJsonbTags(
                "goal",
                goal.getId(),
                List.of("年度"),
                mapper(IGoalMapper.class).selectById(goal.getId()).getTags());

        var honor = new HonorRecordEntity();
        honor.setUserId(42L);
        honor.setTitle("标签荣誉");
        honor.setHonorDate(LocalDate.of(2024, 1, 1));
        honor.setTags(List.of("竞赛", "省级"));
        mapper(IHonorRecordMapper.class).insert(honor);
        assertJsonbTags(
                "honor_record",
                honor.getId(),
                List.of("竞赛", "省级"),
                mapper(IHonorRecordMapper.class).selectById(honor.getId()).getTags());

        var milestone = new MilestoneEntity();
        milestone.setUserId(42L);
        milestone.setTitle("标签里程碑");
        milestone.setDate(LocalDate.of(2024, 1, 1));
        milestone.setType("life");
        milestone.setTags(List.of("毕业"));
        mapper(IMilestoneMapper.class).insert(milestone);
        assertJsonbTags(
                "milestone",
                milestone.getId(),
                List.of("毕业"),
                mapper(IMilestoneMapper.class).selectById(milestone.getId()).getTags());
    }

    private void assertJsonbTags(String table, long id, List<String> expected, List<String> actual) {
        assertEquals(expected, actual);
        assertEquals(
                "array",
                jdbc.queryForObject("SELECT jsonb_typeof(tags) FROM " + table + " WHERE id=?", String.class, id));
    }

    private RecordImageService images() {
        return new RecordImageService(
                mapper(IAttachmentMapper.class),
                mapper(RecordImageMapper.class),
                org.mockito.Mockito.mock(top.aiolife.record.service.VideoCoverStorage.class));
    }

    @Test
    void 放弃衣物照片只作废本人的未绑定附件且可重复执行() {
        var type = AttachmentBizType.WARDROBE_ITEM;
        var service = images();
        var files = mapper(IAttachmentMapper.class);
        var controller = new WardrobeController(
                new WardrobeItemServiceImpl(mock(WardrobeCategoryMapper.class), service),
                mock(IWardrobeCategoryService.class));
        String key = testId("draft-photo");
        assertThrows(IllegalArgumentException.class, () -> controller.discardPhoto("42", "invalid"));
        file(key, type.getBizType(), 42, 811);
        assertEquals(0, controller.discardPhoto("42", key).getCode());
        assertEquals(811L, files.selectWithObjectByKey(key).getBizId());
        jdbc.update("UPDATE attachment SET biz_id=NULL WHERE file_key=?", key);
        assertEquals(0, controller.discardPhoto("43", key).getCode());
        service.discardUnbound(42, AttachmentBizType.DEVICE, key);
        assertNotNull(files.selectWithObjectByKey(key));
        assertEquals(0, controller.discardPhoto("42", key).getCode());
        assertEquals(0, controller.discardPhoto("42", key).getCode());
        assertNull(files.selectWithObjectByKey(key));
        assertEquals(1, jdbc.queryForObject("SELECT is_deleted FROM attachment WHERE file_key=?", Integer.class, key));
    }

    @Test
    void 四类业务图片从文件关联读取替换和清除() {
        for (var type : List.of(
                AttachmentBizType.DEVICE,
                AttachmentBizType.MOVIE,
                AttachmentBizType.READ_RECORD,
                AttachmentBizType.WARDROBE_ITEM)) {
            String table = switch (type) {
                case DEVICE -> "device";
                case MOVIE -> "movie";
                case READ_RECORD -> "read_record";
                case WARDROBE_ITEM -> "wardrobe_item";
                default -> throw new IllegalStateException();
            };
            String columns =
                    type == AttachmentBizType.MOVIE || type == AttachmentBizType.READ_RECORD ? "title,type" : "name";
            String values = columns.equals("name") ? "'测试图片'" : "'测试图片',1";
            jdbc.update("INSERT INTO " + table + "(id,user_id," + columns + ") VALUES(811,42," + values + ")");
            file(testId("first-" + table), type.getBizType(), 42, 811);
            file(testId("second-" + table), type.getBizType(), 42, 812);
            jdbc.update("UPDATE attachment SET biz_id=NULL WHERE file_key=?", testId("second-" + table));
            var images = images();
            assertEquals(testId("first-" + table), images.find(42, type, 811));
            images.replace(42, type, 811, testId("second-" + table));
            assertEquals(testId("second-" + table), images.find(42, type, 811));
            assertNull(mapper(IAttachmentMapper.class)
                    .selectWithObjectByKey(testId("first-" + table))
                    .getBizId());
            assertNull(images.find(43, type, 811));
            images.replace(42, type, 811, "");
            assertNull(images.find(42, type, 811));
            assertNotNull(mapper(IAttachmentMapper.class).selectWithObjectByKey(testId("second-" + table)));
        }
    }

    @Test
    void 图片绑定校验归属类型和删除状态且失败保留原图() {
        jdbc.update("INSERT INTO device(id,user_id,name) VALUES(811,42,'图片测试'),(812,43,'其他人')");
        file(testId("100001"), "device_cover", 42, 811);
        file(testId("100002"), "device_cover", 43, 812);
        file(testId("100003"), "movie_cover", 42, 900);
        file(testId("100004"), "device_cover", 42, 813);
        jdbc.update("UPDATE attachment SET is_deleted=1 WHERE file_key=?", testId("100004"));
        var images = images();
        for (String id : List.of(testId("100006"), testId("100002"), testId("100003"), testId("100004"))) {
            assertThrows(IllegalArgumentException.class, () -> images.replace(42, AttachmentBizType.DEVICE, 811, id));
            assertEquals(testId("100001"), images.find(42, AttachmentBizType.DEVICE, 811));
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> images.replace(42, AttachmentBizType.DEVICE, 812, testId("100001")));
    }

    @Test
    void 同图用于多件物品时复制附件归属而不迁走原图() {
        jdbc.update("INSERT INTO device(id,user_id,name) VALUES(811,42,'物品一'),(812,42,'物品二')");
        file(testId("100005"), "device_cover", 42, 811);
        var images = images();
        String copied = images.replace(42, AttachmentBizType.DEVICE, 812, testId("100005"));
        assertNotEquals(testId("100005"), copied);
        assertEquals(testId("100005"), images.find(42, AttachmentBizType.DEVICE, 811));
        assertEquals(copied, images.find(42, AttachmentBizType.DEVICE, 812));
        assertEquals(
                mapper(IAttachmentMapper.class)
                        .selectWithObjectByKey(testId("100005"))
                        .getFileName(),
                mapper(IAttachmentMapper.class).selectWithObjectByKey(copied).getFileName());
    }

    private LocalDateTime updated(String table, long id) {
        return jdbc.queryForObject("SELECT update_time FROM " + table + " WHERE id=?", LocalDateTime.class, id);
    }

    private IncomeController incomeController() {
        var service = new top.aiolife.record.service.impl.IncomeServiceImpl(mock(UserDictDataService.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(IIncomeMapper.class));
        return new IncomeController(service);
    }

    private ExpController expenseController() {
        var service = new top.aiolife.record.service.impl.ExpenseServiceImpl(
                mock(UserDictDataService.class), mock(ExpenseTagService.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(IExpenseMapper.class));
        return new ExpController(service, mock(DeviceExpenseService.class));
    }

    private static String testId(String label) {
        return top.aiolife.support.AttachmentTestFixtures.key(label);
    }

    private void file(String id, String type, long owner, long business) {
        jdbc.update(
                "INSERT INTO storage_object(id,bucket,object_key,content_hash,file_size,content_type) VALUES(11,'fixture',?, ?,68,'image/png') ON CONFLICT DO NOTHING",
                "objects/aa/" + "a".repeat(64) + ".png",
                "a".repeat(64));
        Long bound = jdbc.queryForObject(
                                        "SELECT count(*) FROM attachment WHERE biz_type=? AND biz_id=? AND is_deleted=0",
                                        Long.class,
                                        type,
                                        business)
                                > 0
                        && !type.equals("honor_record")
                ? null
                : business;
        jdbc.update(
                "INSERT INTO attachment(id,file_key,storage_object_id,file_name,biz_type,biz_id,user_id,create_user,create_time,update_time) VALUES(?,?,11,?,?,?,?,?,?,?)",
                1000000000000000000L + Integer.toUnsignedLong(id.hashCode()),
                id,
                "fixture.png",
                type,
                bound,
                type.equals("bank_card_template_face") ? null : owner,
                owner,
                OLD_TIME,
                OLD_TIME);
    }

    @Test
    void 收入按年份筛选包含年初年末并保留其他筛选条件() {
        jdbc.update("""
                INSERT INTO income(id,user_id,gross_amount,income_date,income_type_id,is_deleted) VALUES
                (1,42,100,'2025-12-31',1,0),(2,42,200,'2026-01-01',1,0),
                (3,42,100,'2026-12-31',1,0),(4,42,100,'2027-01-01',1,0),
                (5,43,100,'2026-06-01',1,0),(6,42,100,'2026-06-01',1,1),
                (7,42,100,'2026-06-01',2,0)
                """);
        var controller = incomeController();
        var request = new CommonQuery<IncomeQuery>();
        var condition = new IncomeQuery();
        condition.setYear("2026");
        condition.setIncomeTypeId("1");
        request.setCondition(condition);
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var response = controller.query("42", request);
            assertEquals(0, response.getCode());
            assertEquals(2L, response.getData().getTotal());
            assertEquals(
                    List.of("3", "2"),
                    response.getData().getItems().stream()
                            .map(row -> row.getId().toString())
                            .toList());
            condition.setStartTime("2026-07-01");
            assertEquals(
                    List.of("3"),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId().toString())
                            .toList());
            condition.setYear(null);
            condition.setStartTime(null);
            assertEquals(
                    List.of("4", "3", "2", "1"),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId().toString())
                            .toList());

            request.setPageSize(2);
            condition.setSort(LedgerSort.AMOUNT_DESC);
            assertEquals(
                    List.of(2L, 4L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
            request.setPage(2);
            assertEquals(
                    List.of(3L, 1L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
            condition.setSort(LedgerSort.AMOUNT_ASC);
            assertEquals(
                    List.of(1L, 2L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());

            condition.setSort(LedgerSort.DATE_ASC);
            request.setPage(1);
            assertEquals(
                    List.of(1L, 2L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
            request.setPage(2);
            assertEquals(
                    List.of(3L, 4L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
        }
    }

    @Test
    void 支出按年份筛选包含年末最后一秒且排除次年零点() {
        jdbc.update("""
                INSERT INTO expense(id,user_id,bookkeeping_amount,expense_date,expense_time,expense_type_id,pay_type_id,is_deleted) VALUES
                (1,42,100,'2025-12-31','23:59:59',1,1,0),(2,42,200,'2026-01-01','00:00:00',1,1,0),
                (3,42,100,'2026-12-31','23:59:59',1,1,0),(4,42,100,'2027-01-01','00:00:00',1,1,0),
                (5,43,100,'2026-06-01','00:00:00',1,1,0),(6,42,100,'2026-06-01','00:00:00',1,1,1),
                (7,42,100,'2026-06-01','00:00:00',2,1,0)
                """);
        var controller = expenseController();
        var request = new CommonQuery<ExpenseQuery>();
        var condition = new ExpenseQuery();
        condition.setYear("2026");
        condition.setExpenseTypeId("1");
        request.setCondition(condition);
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var response = controller.query("42", request);
            assertEquals(0, response.getCode());
            assertEquals(2L, response.getData().getTotal());
            assertEquals(
                    List.of("3", "2"),
                    response.getData().getItems().stream()
                            .map(row -> row.getId().toString())
                            .toList());
            condition.setStartTime(LocalDateTime.of(2026, 7, 1, 0, 0));
            assertEquals(
                    List.of("3"),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId().toString())
                            .toList());
            condition.setYear(null);
            condition.setStartTime(null);
            assertEquals(
                    List.of("4", "3", "2", "1"),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId().toString())
                            .toList());

            request.setPageSize(2);
            condition.setSort(LedgerSort.AMOUNT_DESC);
            assertEquals(
                    List.of(2L, 4L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
            request.setPage(2);
            assertEquals(
                    List.of(3L, 1L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
            condition.setSort(LedgerSort.AMOUNT_ASC);
            assertEquals(
                    List.of(1L, 2L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());

            condition.setSort(LedgerSort.DATE_ASC);
            request.setPage(1);
            assertEquals(
                    List.of(1L, 2L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
            request.setPage(2);
            assertEquals(
                    List.of(3L, 4L),
                    controller.query("42", request).getData().getItems().stream()
                            .map(row -> row.getId())
                            .toList());
        }
    }

    @Test
    void 修改收入维护审计字段且不修改创建信息和其他用户记录() {
        jdbc.update("""
                INSERT INTO income(id,user_id,gross_amount,income_date,income_type_id,create_user,create_time,update_user,update_time)
                VALUES (1,42,100,'2026-01-01',1,99,?,7,?),(2,43,100,'2026-01-01',1,99,?,7,?)
                """, OLD_TIME, OLD_TIME, OLD_TIME, OLD_TIME);
        var controller = incomeController();
        var change = new IncomeUpdateReq();
        change.setGrossAmount(new BigDecimal("200"));
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertTrue(controller.update("42", "1", change).getData());
            assertThrows(ApiException.class, () -> controller.update("42", "2", change));
        }
        var saved = mapper(IIncomeMapper.class).selectById(1);
        assertEquals(new BigDecimal("200.00"), saved.getGrossAmount());
        assertTrue(saved.getUpdateTime().isAfter(OLD_TIME));
        assertEquals(42L, saved.getUpdateUser());
        assertEquals(OLD_TIME, saved.getCreateTime());
        assertEquals(99L, saved.getCreateUser());
        var foreign = mapper(IIncomeMapper.class).selectById(2);
        assertEquals(new BigDecimal("100.00"), foreign.getGrossAmount());
        assertEquals(OLD_TIME, foreign.getUpdateTime());
        assertEquals(7L, foreign.getUpdateUser());
    }

    @Test
    void 修改支出维护审计字段且不修改创建信息和其他用户记录() {
        jdbc.update("""
                INSERT INTO expense(id,user_id,bookkeeping_amount,expense_date,expense_time,expense_type_id,pay_type_id,create_user,create_time,update_user,update_time)
                VALUES (1,42,100,'2026-01-01','00:00:00',1,1,99,?,7,?),(2,43,100,'2026-01-01','00:00:00',1,1,99,?,7,?)
                """, OLD_TIME, OLD_TIME, OLD_TIME, OLD_TIME);
        var controller = expenseController();
        var change = new ExpenseUpdateReq();
        change.setId(1L);
        change.setBookkeepingAmount(new BigDecimal("200"));
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertEquals(0, controller.update("42", change).getCode());
            change.setId(2L);
            assertThrows(ApiException.class, () -> controller.update("42", change));
        }
        var saved = mapper(IExpenseMapper.class).selectById(1);
        assertEquals(new BigDecimal("200.00"), saved.getBookkeepingAmount());
        assertNull(saved.getTransactionAmount());
        assertTrue(saved.getUpdateTime().isAfter(OLD_TIME));
        assertEquals(42L, saved.getUpdateUser());
        assertEquals(OLD_TIME, saved.getCreateTime());
        assertEquals(99L, saved.getCreateUser());
        var foreign = mapper(IExpenseMapper.class).selectById(2);
        assertEquals(new BigDecimal("100.00"), foreign.getBookkeepingAmount());
        assertEquals(OLD_TIME, foreign.getUpdateTime());
        assertEquals(7L, foreign.getUpdateUser());
    }

    @Test
    void 银行卡新增更换卡面清空及删除都能执行真实SQL() {
        var files = mapper(BankCardFileMapper.class);
        var service = new BankCardService(
                mapper(BankCardMapper.class),
                mock(BankCardCrypto.class),
                mock(BankCardDictionaryGuard.class),
                mapper(BankCardDictionaryMapper.class),
                mapper(BankCardTagMapper.class),
                mapper(BankCardTagRelMapper.class),
                files,
                mapper(IAttachmentMapper.class),
                org.mockito.Mockito.mock(top.aiolife.record.service.VideoCoverStorage.class),
                mapper(BankCardCoverTemplateMapper.class),
                mock(BankCardCoverTemplateService.class));
        var request = new BankCardReq();
        request.setCustomBankName("Fixture Bank");
        request.setCardType("debit");
        request.setStatus("normal");
        long id = Long.parseLong(service.save(42, null, request).getId());
        String first = testId("1"), second = testId("2"), foreign = testId("3");
        file(first, "bank_card_face", 42, id);
        file(second, "bank_card_face", 42, id);
        file(foreign, "bank_card_face", 43, id);
        request.setCoverFileIds(List.of(second));
        service.save(42, id, request);
        assertEquals(
                1, jdbc.queryForObject("SELECT is_deleted FROM attachment WHERE file_key=?", Integer.class, first));
        assertEquals(
                0, jdbc.queryForObject("SELECT is_deleted FROM attachment WHERE file_key=?", Integer.class, second));
        request.setCoverFileIds(List.of());
        service.save(42, id, request);
        assertEquals(
                1, jdbc.queryForObject("SELECT is_deleted FROM attachment WHERE file_key=?", Integer.class, second));
        assertEquals(
                0, jdbc.queryForObject("SELECT is_deleted FROM attachment WHERE file_key=?", Integer.class, foreign));
        service.delete(42, id);
        assertNull(mapper(BankCardMapper.class).selectById(id));
    }

    @Test
    void 银行启用状态按数字映射而不是PostgreSQL布尔结果() {
        jdbc.update("INSERT INTO sys_dict_type(id,dict_type,is_enabled) VALUES (1,'bank',1)");
        jdbc.update(
                "INSERT INTO sys_dict_data(id,dict_type_id,dict_label,dict_value,is_enabled) VALUES (1,1,'Fixture','fixture',1)");
        assertEquals(
                1,
                mapper(BankCardDictionaryMapper.class).selectBanks().getFirst().isEnabled());
        jdbc.update("UPDATE sys_dict_type SET is_enabled=0 WHERE id=1");
        session.clearCache();
        assertEquals(
                0,
                mapper(BankCardDictionaryMapper.class).selectBanks().getFirst().isEnabled());
    }

    @Test
    void 银行卡标签按非空排序值和ID排序且隔离用户() {
        jdbc.update(
                "INSERT INTO user_dict_data(id,user_id,dict_type,dict_label,sort_order) VALUES (1,42,'bank_card_tag','first',0),(2,42,'bank_card_tag','second',0),(3,43,'bank_card_tag','foreign',0)");
        assertEquals(
                List.of("1", "2"),
                mapper(BankCardTagMapper.class).selectTags(42).stream()
                        .map(tag -> tag.id())
                        .toList());
    }

    @Test
    void 模板卡面排除指定文件及传空删除均不越过业务范围() {
        String first = testId("1"), second = testId("2"), other = testId("3");
        file(first, "bank_card_template_face", 42, 10);
        file(second, "bank_card_template_face", 42, 10);
        file(other, "bank_card_template_face", 42, 11);
        var files = mapper(BankCardFileMapper.class);
        assertEquals(1, files.deleteTemplateCoversExcept(42, 10, second));
        files.bindTemplateCover(10, 42, second);
        assertEquals(1, files.deleteTemplateCoversExcept(42, 10, null));
        assertEquals(
                0, jdbc.queryForObject("SELECT is_deleted FROM attachment WHERE file_key=?", Integer.class, other));
    }

    private WereadServiceImpl weread(WereadClient client) {
        return new WereadServiceImpl(
                mapper(UserThirdPartyAccountMapper.class),
                client,
                new WereadReadCache(RedisReadFixture.cache(), JsonConfig.apiMapper()),
                new top.aiolife.record.notification.NotificationCryptoService("synthetic-test-master-key"));
    }

    private void connection(long id, long owner, String platform, String meta) {
        jdbc.update(
                "INSERT INTO user_third_party_account(id,user_id,platform,access_token_ciphertext,meta_fields,update_time) VALUES (?,?,?,?,CAST(? AS jsonb),?)",
                id,
                owner,
                platform,
                new top.aiolife.record.notification.NotificationCryptoService("synthetic-test-master-key")
                        .encrypt("user-bind", "wrk-fixture", "user_bind:" + owner),
                meta,
                OLD_TIME);
    }

    @Test
    void 停用绑定保留凭证并隔离用户及平台且重新启用后恢复可用() {
        connection(1, 42, "weread", "{\"connectionVersion\":\"v1\"}");
        jdbc.update("""
                INSERT INTO user_third_party_account(id,user_id,platform,platform_username)
                VALUES (2,42,'github','fixture')
                """);
        var accounts = mapper(UserThirdPartyAccountMapper.class);
        var reader = weread(mock(WereadClient.class));
        var redis = mock(RedisUtil.class);
        var service = new UserThirdPartyAccountServiceImpl(
                reader,
                redis,
                mock(ThirdPartyAccountVerificationClient.class),
                new NotificationCryptoService("synthetic-test-master-key"));
        ReflectionTestUtils.setField(service, "baseMapper", accounts);
        var original = accounts.selectById(1L);
        assertThrows(IllegalArgumentException.class, () -> service.setEnabledForUser(43, 1, false));
        assertTrue(reader.connection(42).connected());
        assertTrue(service.setEnabledForUser(42, 1, false));
        assertFalse(reader.connection(42).connected());
        assertNull(service.getBindByUserIdAndPlatform(42L, "weread"));
        assertEquals(List.of("github"), accounts.selectBoundPlatformsForNavigation(42));
        assertEquals(1, service.listForUser(42).size());
        var managed = service.listForUser(42, true);
        assertEquals(2, managed.size());
        assertFalse(managed.stream()
                .filter(binding -> binding.getId().equals(1L))
                .findFirst()
                .orElseThrow()
                .getEnabled());
        var disabled = accounts.selectById(1L);
        assertFalse(disabled.getEnabled());
        assertEquals(original.getAccessTokenCiphertext(), disabled.getAccessTokenCiphertext());
        assertEquals(original.getMetaFields(), disabled.getMetaFields());
        original.setAccessToken("fixture-key");
        assertThrows(IllegalArgumentException.class, () -> service.createForUser(42, original));
        assertTrue(service.setEnabledForUser(42, 1, true));
        assertTrue(reader.connection(42).connected());
        assertEquals(
                "wrk-fixture", service.getBindByUserIdAndPlatform(42L, "weread").getAccessToken());
        assertTrue(service.setEnabledForUser(42, 2, false));
        verify(redis).delete("github:visible:42");
        assertEquals(List.of("weread"), accounts.selectBoundPlatformsForNavigation(42));
    }

    @Test
    void 导航绑定只读取当前用户的有效平台并随解绑更新() {
        jdbc.update("""
                INSERT INTO user_third_party_account(id,user_id,platform,platform_username,is_deleted)
                VALUES (1,42,'github','fixture',0), (2,42,'leetcode',' ',0),
                       (3,42,'csdn','deleted',1), (4,43,'douban','other-user',0),
                       (5,42,'weread','without-key',0)
                """);
        var accounts = mapper(UserThirdPartyAccountMapper.class);
        assertEquals(List.of("github"), accounts.selectBoundPlatformsForNavigation(42L));
        assertEquals(List.of("douban"), accounts.selectBoundPlatformsForNavigation(43L));
        accounts.deleteById(5L);
        connection(6, 42, "weread", null);
        assertEquals(
                List.of("github", "weread"),
                accounts.selectBoundPlatformsForNavigation(42L).stream()
                        .sorted()
                        .toList());
        accounts.deleteById(1L);
        assertEquals(List.of("weread"), accounts.selectBoundPlatformsForNavigation(42L));
    }

    @Test
    void 微信读书同步和解绑保留扩展元数据并隔离用户和平台() throws Exception {
        connection(1, 42, "weread", "{\"connectionVersion\":\"v1\",\"extra\":{\"keep\":true}}");
        connection(2, 43, "weread", "{\"connectionVersion\":\"v2\"}");
        connection(3, 42, "github", "{}");
        var client = mock(WereadClient.class);
        when(client.call(anyString(), anyString(), anyMap()))
                .thenReturn(JsonMapper.builderWithJackson2Defaults().build().readTree("{\"books\":[],\"hasMore\":0}"));
        var service = weread(client);
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var result = service.sync(42L, "overall", 0);
            var stored = mapper(UserThirdPartyAccountMapper.class).selectById(1);
            var metadata = JSON.parseObject(stored.getMetaFields());
            assertEquals(result.path("lastSyncTime").asString(), metadata.getString("lastSyncTime"));
            assertTrue(metadata.getJSONObject("extra").getBooleanValue("keep"));
            assertTrue(updated("user_third_party_account", 1).isAfter(OLD_TIME));
            service.disconnect(42L);
        }
        assertNull(mapper(UserThirdPartyAccountMapper.class).selectById(1));
        assertNull(jdbc.queryForObject(
                "SELECT access_token_ciphertext FROM user_third_party_account WHERE id=1", String.class));
        var after = JSON.parseObject(
                jdbc.queryForObject("SELECT meta_fields::text FROM user_third_party_account WHERE id=1", String.class));
        assertFalse(after.containsKey("lastSyncTime"));
        assertTrue(after.containsKey("extra"));
        var crypto = new top.aiolife.record.notification.NotificationCryptoService("synthetic-test-master-key");
        assertEquals(
                "wrk-fixture",
                crypto.decrypt(
                        "user-bind",
                        mapper(UserThirdPartyAccountMapper.class).selectById(2).getAccessTokenCiphertext(),
                        "user_bind:43"));
        assertEquals(
                "wrk-fixture",
                crypto.decrypt(
                        "user-bind",
                        mapper(UserThirdPartyAccountMapper.class).selectById(3).getAccessTokenCiphertext(),
                        "user_bind:42"));
    }

    @Test
    void 旧连接版本其他用户及已删除记录不能写入同步时间且空元数据可解绑() {
        connection(1, 42, "weread", "{\"connectionVersion\":\"new\"}");
        var binds = mapper(UserThirdPartyAccountMapper.class);
        var now = LocalDateTime.now();
        assertEquals(0, binds.recordWereadSync(1, 42, "old", now.toString(), now));
        assertEquals(0, binds.recordWereadSync(1, 43, "new", now.toString(), now));
        jdbc.update("UPDATE user_third_party_account SET is_deleted=1 WHERE id=1");
        assertEquals(0, binds.recordWereadSync(1, 42, "new", now.toString(), now));
        connection(2, 42, "weread", null);
        assertEquals(1, binds.clearWereadCredentials(42, now));
        assertEquals(
                "{}",
                jdbc.queryForObject("SELECT meta_fields::text FROM user_third_party_account WHERE id=2", String.class));
    }

    @Test
    void 修改资料都会更新审计时间且不覆盖创建时间() {
        var users = new UserServiceImpl(
                mapper(UserMapper.class),
                mock(ApiKeyMapper.class),
                mock(LoginSessionService.class),
                mock(LoginLogMapper.class),
                mock(IMailService.class),
                mock(RedisUtil.class),
                mock(UserSecondaryLockMenuMapper.class),
                mock(SecondaryLockMenuResolver.class),
                mock(UserAvatarFileService.class),
                mock(AuthAttemptStore.class),
                mock(UsernameChangeService.class),
                mock(UserProfileCache.class));
        var change = new UserEntity();
        change.setId(42L);
        change.setNickname("after");
        change.setUpdateUser(99L);
        var created = mapper(UserMapper.class).selectById(42).getCreateTime();
        users.updateUser(change, new UpdateUserReq());
        assertTrue(updated("sys_user", 42).isAfter(OLD_TIME));
        assertEquals(99L, mapper(UserMapper.class).selectById(42).getUpdateUser());
        assertEquals(created, mapper(UserMapper.class).selectById(42).getCreateTime());
    }

    @Test
    void 已固定闪念优先于更新时间且取消固定后按原时间归位() {
        jdbc.update("""
                INSERT INTO thought(id,user_id,content,is_pinned,update_time) VALUES
                (1,42,'旧闪念',1,'2025-01-01'),(2,42,'新闪念',0,'2026-01-01'),
                (3,42,'已固定',1,'2025-02-01'),(4,43,'其他用户',1,'2026-02-01')
                """);
        var service = new ThoughtServiceImpl(mapper(IThoughtMapper.class));
        assertEquals(
                List.of(3L, 1L),
                service.pageForUser(42L, null, 1, 2).getItems().stream()
                        .map(ThoughtEntity::getId)
                        .toList());
        var update = new ThoughtEntity();
        update.setIsPinned(0);
        service.updateForUser(42L, 1L, update);
        assertEquals(
                List.of(3L, 2L),
                service.pageForUser(42L, null, 1, 2).getItems().stream()
                        .map(ThoughtEntity::getId)
                        .toList());
        assertEquals(
                List.of(1L),
                service.pageForUser(42L, null, 2, 2).getItems().stream()
                        .map(ThoughtEntity::getId)
                        .toList());
    }

    @Test
    void 已固定设备优先于购买日期和指定排序且跨页连续() {
        jdbc.update("""
                INSERT INTO device(id,user_id,name,is_pinned,purchase_date,purchase_price) VALUES
                (1,42,'旧设备',1,'2025-01-01',30),(2,42,'未填价格',1,'2025-02-01',NULL),
                (3,42,'新设备',0,'2026-01-01',0),(4,42,'其他分类',1,'2026-02-01',10)
                """);
        var service = new DeviceServiceImpl(images());
        ReflectionTestUtils.setField(service, "baseMapper", mapper(IDeviceMapper.class));
        var query = new DeviceQuery();
        query.setKeyword("设备");
        assertEquals(
                List.of(1L, 3L),
                service.pageForUser(42L, query, 1, 2).getItems().stream()
                        .map(DeviceEntity::getId)
                        .toList());
        query.setKeyword(null);
        query.setSort(DeviceSort.PRICE_ASC);
        assertEquals(
                List.of(4L, 1L),
                service.pageForUser(42L, query, 1, 2).getItems().stream()
                        .map(DeviceEntity::getId)
                        .toList());
        assertEquals(
                List.of(2L, 3L),
                service.pageForUser(42L, query, 2, 2).getItems().stream()
                        .map(DeviceEntity::getId)
                        .toList());
    }

    @Test
    void 设备喜爱度和价格先排序再分页且未填写排最后() {
        jdbc.update("""
                INSERT INTO device(id,user_id,name,rating,purchase_price) VALUES
                (1,42,'fixture',5,0),(2,42,'fixture',0,30),
                (3,42,'fixture',2,NULL),(4,42,'fixture',2,30)
                """);
        var service = new DeviceServiceImpl(images());
        ReflectionTestUtils.setField(service, "baseMapper", mapper(IDeviceMapper.class));
        var expected = java.util.Map.of(
                DeviceSort.RATING_DESC, List.of(1L, 4L, 3L, 2L),
                DeviceSort.RATING_ASC, List.of(4L, 3L, 1L, 2L),
                DeviceSort.PRICE_DESC, List.of(4L, 2L, 1L, 3L),
                DeviceSort.PRICE_ASC, List.of(1L, 4L, 2L, 3L));
        expected.forEach((sort, order) -> {
            var query = new DeviceQuery();
            query.setSort(sort);
            var ids = new ArrayList<Long>();
            for (int page = 1; page <= 2; page++) {
                service.pageForUser(42L, query, page, 2).getItems().forEach(row -> ids.add(row.getId()));
            }
            assertEquals(order, ids, sort.name());
        });
    }

    @Test
    void 设备空日期放最后且同日期记录跨页不重不漏() {
        for (long id : List.of(1L, 2L, 3L, 4L, 5L)) {
            jdbc.update(
                    "INSERT INTO device(id,user_id,name,purchase_date) VALUES (?,42,'fixture',CAST(? AS date))",
                    id,
                    id <= 2 ? null : "2026-11-10");
        }
        var deviceService = new DeviceServiceImpl(images());
        ReflectionTestUtils.setField(deviceService, "baseMapper", mapper(IDeviceMapper.class));
        var controller = new DeviceController(deviceService, mock(DeviceExpenseService.class));
        var request = new CommonQuery<DeviceQuery>();
        request.setCondition(new DeviceQuery());
        request.setPageSize(2);
        var ids = new ArrayList<String>();
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            for (int page = 1; page <= 4; page++) {
                request.setPage(page);
                var response = controller.query("42", request);
                assertEquals(0, response.getCode());
                assertEquals(5L, response.getData().getTotal());
                response.getData().getItems().forEach(row -> ids.add(row.getId().toString()));
            }
        }
        assertEquals(List.of("5", "4", "3", "2", "1"), ids);
    }

    @Test
    void 正序可空排序值在前且查询保留筛选条件() {
        jdbc.update(
                "INSERT INTO task(id,user_id,title,due_date) VALUES (1,42,'empty',NULL),(2,42,'dated','2026-11-16 00:00:00'),(3,43,'foreign',NULL)");
        var query = new LambdaQueryWrapper<TaskEntity>().eq(TaskEntity::getUserId, 42L);
        QueryOrder.ascNullsFirst(query, TaskEntity::getDueDate, TaskEntity::getId);
        assertEquals(
                List.of(1L, 2L),
                mapper(ITaskMapper.class).selectList(query).stream()
                        .map(TaskEntity::getId)
                        .toList());
    }

    @Test
    void 笔记切换隐藏保持时间但修改内容会更新时间() {
        jdbc.update(
                "INSERT INTO memo(id,user_id,title,content,update_time) VALUES (1,42,'fixture','before',?)", OLD_TIME);
        var memoService = new top.aiolife.record.service.impl.MemoServiceImpl();
        ReflectionTestUtils.setField(memoService, "baseMapper", mapper(IMemoMapper.class));
        var controller = new MemoController(memoService);
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var hidden = new MemoUpdateReq();
            hidden.setHiddenContent(true);
            controller.update("42", "1", hidden);
            assertEquals(OLD_TIME, updated("memo", 1));
            var favorite = new MemoUpdateReq();
            favorite.setFavorite(true);
            controller.update("42", "1", favorite);
            assertEquals(1, jdbc.queryForObject("SELECT favorite FROM memo WHERE id=1", Integer.class));
            assertEquals(OLD_TIME, updated("memo", 1));
            favorite.setFavorite(false);
            controller.update("42", "1", favorite);
            assertEquals(0, jdbc.queryForObject("SELECT favorite FROM memo WHERE id=1", Integer.class));
            var content = new MemoUpdateReq();
            content.setContent("after");
            controller.update("42", "1", content);
            assertTrue(updated("memo", 1).isAfter(OLD_TIME));
        }
    }

    @Test
    void 公共分类覆盖修改和隐藏维护更新时间() {
        jdbc.update(
                "INSERT INTO time_tracker_category(id,user_id,name,update_time) VALUES (1,NULL,'public',?),(2,42,'override',?)",
                OLD_TIME,
                OLD_TIME);
        jdbc.update("UPDATE time_tracker_category SET template_id=1 WHERE id=2");
        var service =
                new TimeTrackerCategoryServiceImpl(new TimeTrackerCategoryCache(mock(ApplicationEventPublisher.class)));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(ITimeTrackerCategoryMapper.class));
        ReflectionTestUtils.setField(service, "timeRecordMapper", mapper(ITimeRecordMapper.class));
        var changes = new TimeTrackerCategoryEntity();
        changes.setName("changed");
        service.updateCategory(1L, changes, 42L);
        assertTrue(updated("time_tracker_category", 2).isAfter(OLD_TIME));
        jdbc.update("UPDATE time_tracker_category SET update_time=? WHERE id=2", OLD_TIME);
        session.clearCache();
        service.deleteCategory(1L, 42L);
        assertTrue(updated("time_tracker_category", 2).isAfter(OLD_TIME));
        assertEquals(0, mapper(ITimeTrackerCategoryMapper.class).selectById(2).getIsEnabled());
    }

    @Test
    void 文件绑定维护审计字段且不修改他人文件() {
        jdbc.update("INSERT INTO honor_record(id,user_id,title,honor_date) VALUES(2,42,'附件绑定目标','2026-11-16')");
        String own = testId("1"), other = testId("2");
        file(own, "honor_record", 42, 1);
        file(other, "honor_record", 43, 1);
        var service = new AttachmentServiceImpl(
                mock(MinioUtil.class),
                org.mockito.Mockito.mock(top.aiolife.record.service.VideoCoverStorage.class),
                mapper(top.aiolife.system.mapper.StorageObjectMapper.class),
                org.mockito.Mockito.mock(top.aiolife.record.service.ExternalResourceService.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper(IAttachmentMapper.class));
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            jdbc.update("UPDATE attachment SET biz_id=NULL WHERE file_key=?", own);
            service.bindBizId(List.of(own), "honor_record", 2L);
            assertThrows(IllegalArgumentException.class, () -> service.bindBizId(List.of(other), "honor_record", 2L));
        }
        assertEquals(
                42L, mapper(IAttachmentMapper.class).selectWithObjectByKey(own).getUpdateUser());
        assertTrue(mapper(IAttachmentMapper.class)
                .selectWithObjectByKey(own)
                .getUpdateTime()
                .isAfter(OLD_TIME));
        assertEquals(
                1L, mapper(IAttachmentMapper.class).selectWithObjectByKey(other).getBizId());
        assertEquals(
                OLD_TIME,
                mapper(IAttachmentMapper.class).selectWithObjectByKey(other).getUpdateTime());
    }

    @Test
    void 视频封面任务字段保持审计归属且无业务版本字段() {
        assertDoesNotThrow(() -> mapper(IBVideoMapper.class).selectList(null));
        assertDoesNotThrow(() -> mapper(ImageImportTaskMapper.class).selectList(null));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT count(*) FROM information_schema.columns WHERE table_name='b_video' AND column_name IN ('cover','cover_state','cover_version')",
                        Integer.class));
    }

    @Test
    void 定时任务与视频写入的冲突目标匹配部分唯一索引() {
        var jobs = mapper(ScheduledJobMapper.class);
        assertEquals(1, jobs.insertIfAbsent(scheduledJob("UPSERT_TEST")));
        assertEquals(0, jobs.insertIfAbsent(scheduledJob("UPSERT_TEST")));
        jdbc.update("UPDATE sys_scheduled_job SET is_deleted = 1 WHERE job_code = 'UPSERT_TEST'");
        assertEquals(1, jobs.insertIfAbsent(scheduledJob("UPSERT_TEST")));

        var videos = mapper(IBVideoMapper.class);
        assertEquals(1, videos.insertIgnoreActive(video(1L, "BV1UPSERT")));
        assertEquals(0, videos.insertIgnoreActive(video(2L, "BV1UPSERT")));
        assertEquals(1, videos.insertIgnoreActive(video(3L, "")));
        assertEquals(1, videos.insertIgnoreActive(video(4L, "")));
    }

    @Test
    void 按日删除等待并发修改后保留跨日时迹并清理当天新添明细() throws Exception {
        var exercises = new ExerciseRecordServiceImpl(mock(UserDictDataService.class));
        ReflectionTestUtils.setField(exercises, "baseMapper", mapper(IExerciseRecordMapper.class));
        var records = new TimeRecordServiceImpl(
                mapper(ITimeRecordMapper.class), exercises, null, null, null, null, null, null, null);
        ReflectionTestUtils.setField(records, "baseMapper", mapper(ITimeRecordMapper.class));
        ReflectionTestUtils.setField(records, "timeRecordCacheManager", new ConcurrentMapCacheManager());
        var day = LocalDate.of(2026, 10, 20);
        var tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> jdbc.update("""
                INSERT INTO time_record(id,user_id,date,start_minute,end_minute,duration_minutes)
                VALUES (831,83,?,1,5,5),(832,83,?,6,9,4),(833,84,?,1,3,3)
                """, day, day, day));
        try (var worker = Executors.newSingleThreadExecutor()) {
            var deleting = tx.execute(status -> {
                jdbc.update("UPDATE time_record SET date=? WHERE id=831", day.plusDays(1));
                mapper(ITimeRecordMapper.class).lockOwned(832L, 83L);
                jdbc.update("""
                        INSERT INTO exercise_record(id,user_id,time_record_id,exercise_type_id,exercise_date)
                        VALUES (841,83,831,77,?),(842,83,832,77,?)
                        """, day.plusDays(1), day);
                var pid = new CompletableFuture<Integer>();
                var future = worker.submit(() -> tx.executeWithoutResult(delete -> {
                    pid.complete(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    records.removeByDate(day, 83L);
                }));
                // 确认删除方已经读到旧快照且正在等本事务，避免靠线程启动时机碰运气。
                int waiter = pid.orTimeout(10, TimeUnit.SECONDS).join();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (!Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT pg_backend_pid() = ANY(pg_blocking_pids(?))", Boolean.class, waiter))) {
                    if (future.isDone() || System.nanoTime() >= deadline) {
                        fail("删除事务没有等待时迹行锁");
                    }
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
                return future;
            });
            deleting.get(10, TimeUnit.SECONDS);
            assertEquals(
                    List.of(831L, 833L),
                    jdbc.queryForList(
                            "SELECT id FROM time_record WHERE id IN (831,832,833) AND is_deleted=0 ORDER BY id",
                            Long.class));
            assertEquals(
                    List.of(841L),
                    jdbc.queryForList(
                            "SELECT id FROM exercise_record WHERE id IN (841,842) AND is_deleted=0", Long.class));
        } finally {
            tx.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM exercise_record WHERE id IN (841,842)");
                jdbc.update("DELETE FROM time_record WHERE id IN (831,832,833)");
            });
        }
    }

    @Test
    void 公共时迹分类只能在同一上级下排序且保留个人覆盖() {
        long parentId = 9_223_372_036_854_775_701L;
        long firstId = parentId + 1;
        long secondId = parentId + 2;
        long overrideId = parentId + 3;
        jdbc.update("""
                INSERT INTO time_tracker_category(id, name, parent_id, sort_order, is_enabled, user_id, template_id)
                VALUES (?, 'parent', NULL, 50, 1, NULL, NULL),
                       (?, 'first', ?, 10, 1, NULL, NULL),
                       (?, 'second', ?, 20, 0, NULL, NULL),
                       (?, 'override', NULL, 99, 1, 42, ?)
                """, parentId, firstId, parentId, secondId, parentId, overrideId, firstId);
        var cache = mock(TimeTrackerCategoryCache.class);
        var service = new TimeTrackerCategoryServiceImpl(cache);
        ReflectionTestUtils.setField(service, "baseMapper", mapper(ITimeTrackerCategoryMapper.class));

        var order = service.adminMoveCategory(firstId, secondId, true);
        assertEquals(
                List.of(secondId, firstId), order.stream().map(row -> row.id()).toList());
        assertEquals(List.of(0, 10), order.stream().map(row -> row.sortOrder()).toList());
        assertThrows(IllegalArgumentException.class, () -> service.adminMoveCategory(firstId, parentId, true));
        assertThrows(IllegalArgumentException.class, () -> service.adminMoveCategory(firstId, overrideId, true));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT sort_order FROM time_tracker_category WHERE id = ?", Integer.class, secondId));
        assertEquals(
                parentId,
                jdbc.queryForObject("SELECT parent_id FROM time_tracker_category WHERE id = ?", Long.class, secondId));
        assertEquals(
                99,
                jdbc.queryForObject(
                        "SELECT sort_order FROM time_tracker_category WHERE id = ?", Integer.class, overrideId));
        verify(cache).evictAfterCommit(null);
    }

    @Test
    void 时迹分类删除落为逻辑删除() {
        var categories = mapper(ITimeTrackerCategoryMapper.class);
        var category = new TimeTrackerCategoryEntity();
        category.setUserId(42L);
        category.setName("fixture");
        category.fillCreateCommonField(42L);
        categories.insert(category);
        assertNotNull(category.getId());
        categories.deleteById(category.getId());
        assertNull(categories.selectById(category.getId()));
        assertEquals(
                1,
                jdbc.queryForObject(
                                "SELECT is_deleted FROM time_tracker_category WHERE id = ?",
                                Integer.class,
                                category.getId())
                        .intValue());
    }

    @Test
    void 审计字段和字典启用状态满足契约() {
        var audit = jdbc.queryForList("""
                SELECT c.table_name, c.column_name
                FROM information_schema.columns c
                JOIN information_schema.tables t
                  ON t.table_schema = c.table_schema
                 AND t.table_name = c.table_name
                 AND t.table_type = 'BASE TABLE'
                WHERE c.table_schema = current_schema()
                  AND c.table_name NOT IN ('flyway_schema_history')
                  AND c.column_name IN ('create_time', 'update_time')
                  AND (c.is_nullable = 'YES' OR c.column_default IS NULL)
                """);
        assertTrue(audit.isEmpty(), "审计字段仍需默认值或非空: " + audit);

        assertEquals("NO", jdbc.queryForObject("""
                SELECT is_nullable FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'sys_dict_data' AND column_name = 'is_enabled'
                """, String.class));
        assertEquals("NO", jdbc.queryForObject("""
                SELECT is_nullable FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'sys_dict_type' AND column_name = 'is_enabled'
                """, String.class));
        assertEquals("YES", jdbc.queryForObject("""
                SELECT is_nullable FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'user_dict_data' AND column_name = 'is_enabled'
                """, String.class));
        assertEquals(3, jdbc.queryForObject("""
                SELECT count(*) FROM pg_constraint
                WHERE conname IN ('ck_sys_dict_type_enabled', 'ck_sys_dict_data_enabled', 'ck_user_dict_data_enabled')
                """, Integer.class).intValue());

        jdbc.update(
                "INSERT INTO user_dict_data(id, user_id, dict_type, is_enabled) VALUES (9001, 42, 'fixture', NULL)");
        jdbc.update("INSERT INTO user_dict_data(id, user_id, dict_type, is_enabled) VALUES (9002, 42, 'fixture', 1)");
    }

    private ScheduledJobEntity scheduledJob(String code) {
        var job = new ScheduledJobEntity();
        job.setJobCode(code);
        job.setName("fixture");
        job.setCron("0 0 1 * * ?");
        job.setIsEnabled(1);
        job.setRevision(0);
        job.fillCreateCommonField(null);
        return job;
    }

    private BVideoEntity video(long id, String bvid) {
        var video = new BVideoEntity();
        video.setId(id);
        video.setUserId(42L);
        video.setTitle("fixture");
        video.setUrl("https://example.test/v");
        video.setDurationSeconds(1);
        video.setBvid(bvid);
        video.fillCreateCommonField(42L);
        return video;
    }
}
