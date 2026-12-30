package top.aiolife.database;

import cn.dev33.satoken.stp.StpUtil;
import com.alibaba.druid.pool.DruidDataSource;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import top.aiolife.capture.service.CaptureRequests;
import top.aiolife.capture.service.CaptureSecurity;
import top.aiolife.capture.service.DoubanCaptureService;
import top.aiolife.capture.service.DoubanSourceGuard;
import top.aiolife.capture.service.DoubanSyncCoverService;
import top.aiolife.config.JsonConfig;
import top.aiolife.config.MinioConfig;
import top.aiolife.config.RedissonConfig;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.lock.StorageObjectLock;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.DoubanCoverUrlPolicy;
import top.aiolife.record.service.ExternalResourceService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.VideoCoverDownloader;
import top.aiolife.record.service.VideoCoverStorage;
import top.aiolife.record.service.impl.AttachmentServiceImpl;
import top.aiolife.record.service.impl.MovieServiceImpl;
import top.aiolife.record.service.impl.ReadRecordServiceImpl;
import top.aiolife.support.PostgresFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static top.aiolife.support.ImageFixtures.image;

/** 单连接池验证完整采集链路，外部 HTTP 和 MinIO 用替身，数据库与 Redis 使用隔离实例。 */
@ActiveProfiles("test")
@SpringBootTest(
        classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.datasource.druid.max-active=1", "spring.datasource.druid.max-wait=1500"})
@Import({
    CaptureRequests.class,
    CaptureSecurity.class,
    DoubanCaptureService.class,
    DoubanSourceGuard.class,
    DoubanSyncCoverService.class,
    JsonConfig.class,
    RedissonConfig.class,
    DistributedLockExecutor.class,
    StorageObjectLock.class,
    RecordImageService.class,
    CreativeWorkService.class,
    DoubanCoverUrlPolicy.class,
    ExternalResourceService.class,
    VideoCoverStorage.class,
    AttachmentServiceImpl.class,
    MovieServiceImpl.class,
    ReadRecordServiceImpl.class
})
class DoubanSyncTransactionIntegrationTest {
    private static final long USER = 922008L;
    private static final String URL = "https://movie.douban.com/subject/92200801/";
    private static final String COVER = "https://img1.doubanio.com/view/photo/l/public/p92200801.jpg";

    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void isolatedServices(DynamicPropertyRegistry properties) throws Exception {
        PostgresFixture.register(properties);
        REDIS.start();
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @AfterAll
    static void stopRedis() {
        REDIS.stop();
    }

    @Autowired
    DoubanCaptureService capture;

    @Autowired
    IMovieService movies;

    @Autowired
    IReadRecordService books;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    ObjectMapper json;

    @Autowired
    StringRedisTemplate redis;

    @MockitoBean
    VideoCoverDownloader downloader;

    @MockitoBean
    MinioUtil minio;

    @MockitoBean
    MinioConfig config;

    @MockitoBean
    UserDictDataService dictionaries;

    private DruidDataSource pool;

    @BeforeEach
    void setup() throws Exception {
        pool = dataSource.unwrap(DruidDataSource.class);
        assertEquals(1, pool.getMaxActive());
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES(?, 'sync-pool-test', '测试')", USER);
        when(config.getBucketName()).thenReturn("cover-transaction-fixture");
        when(minio.objectExists(anyString(), anyString())).thenAnswer(call -> {
            assertIdle();
            return false;
        });
        doAnswer(call -> {
                    assertIdle();
                    return null;
                })
                .when(minio)
                .putObject(anyString(), anyString(), any(), anyLong(), anyString());
        when(downloader.downloadDouban(anyString())).thenAnswer(call -> {
            assertIdle();
            return image("png");
        });
    }

    private void assertIdle() {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        assertEquals(0, pool.getActiveCount());
    }

    @AfterEach
    void cleanup() {
        for (String table : List.of("movie", "read_record", "attachment")) {
            jdbc.update("DELETE FROM " + table + " WHERE user_id=?", USER);
        }
        jdbc.update("DELETE FROM external_resource WHERE create_user=?", USER);
        jdbc.update("DELETE FROM storage_object WHERE bucket='cover-transaction-fixture' AND create_user=?", USER);
        jdbc.update(
                "DELETE FROM creative_work WHERE platform='douban' AND resource_type='movie_subject' AND external_key='92200801'");
        jdbc.update("DELETE FROM sys_user WHERE id=?", USER);
        var keys = redis.keys("aio:capture:request:v2:" + USER + ":*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private ObjectNode request(String status) {
        return json.createObjectNode()
                .put("url", URL)
                .put("status", status)
                .put("idempotencyKey", UUID.randomUUID().toString());
    }

    @Test
    void 元数据抓取和共享封面写入期间连接空闲且重放不重复抓取() throws Exception {
        var request = request("completed");
        var connection = mock(Connection.class, RETURNS_SELF);
        var response = mock(Connection.Response.class);
        when(connection.execute()).thenAnswer(call -> {
            assertIdle();
            return response;
        });
        when(response.body()).thenReturn("{\"title\":\"共享作品\",\"cover_url\":\"" + COVER + "\"}");
        try (var login = mockStatic(StpUtil.class);
                var network = mockStatic(Jsoup.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(USER);
            network.when(() -> Jsoup.connect("https://m.douban.com/rexxar/api/v2/movie/92200801"))
                    .thenReturn(connection);
            var result = capture.sync(USER, request);
            assertEquals("created", result.path("operation").asString());
            assertEquals(result, capture.sync(USER, request));
            assertEquals("共享作品", jdbc.queryForObject("SELECT title FROM movie WHERE user_id=?", String.class, USER));
            verify(connection).execute();
            verify(downloader).downloadDouban(COVER);
            verify(minio).putObject(anyString(), anyString(), any(), anyLong(), eq("image/png"));
        }
    }

    @Test
    void 慢下载时其他查询可执行且同条目取消后不会复活() throws Exception {
        var request = request("completed");
        request.putObject("metadata").put("title", "测试影片").put("coverImgUrl", COVER);
        var entered = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        doAnswer(call -> {
                    assertIdle();
                    entered.countDown();
                    assertTrue(resume.await(10, TimeUnit.SECONDS));
                    return image("png");
                })
                .when(downloader)
                .downloadDouban(COVER);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var create = executor.submit(() -> {
                try (var login = mockStatic(StpUtil.class)) {
                    login.when(StpUtil::getLoginIdAsLong).thenReturn(USER);
                    return capture.sync(USER, request);
                }
            });
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                assertIdle();
                assertEquals(1, jdbc.queryForObject("SELECT 1", Integer.class));
                assertThrows(ResponseStatusException.class, () -> capture.sync(USER, request));
                var cancel = executor.submit(() -> capture.sync(USER, request("removed")));
                assertThrows(TimeoutException.class, () -> cancel.get(200, TimeUnit.MILLISECONDS));
                assertIdle();
                resume.countDown();
                var created = create.get(5, TimeUnit.SECONDS);
                var removed = cancel.get(5, TimeUnit.SECONDS);
                assertEquals("deleted", removed.path("operation").asString());
                assertEquals(created.path("id"), removed.path("id"));
                assertEquals(
                        1,
                        jdbc.queryForObject(
                                "SELECT count(*) FROM attachment WHERE user_id=? AND biz_id IS NOT NULL",
                                Integer.class,
                                USER));
                assertEquals(created, capture.sync(USER, request));
                assertEquals(
                        0,
                        jdbc.queryForObject(
                                "SELECT count(*) FROM movie WHERE user_id=? AND is_deleted=0", Integer.class, USER));
            } finally {
                resume.countDown();
            }
        }
    }

    @Test
    void 事务前准备失败与写入回滚均允许原请求重试() {
        var request = request("completed");
        request.putObject("metadata").put("title", "重试");
        jdbc.update("DELETE FROM sys_user WHERE id=?", USER);
        assertThrows(ResponseStatusException.class, () -> capture.sync(USER, request));
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES(?, 'sync-pool-test', '测试')", USER);
        jdbc.execute("ALTER TABLE movie ADD CONSTRAINT fixture_fail_write CHECK (user_id <> 922008)");
        try {
            assertThrows(DataIntegrityViolationException.class, () -> capture.sync(USER, request));
        } finally {
            jdbc.execute("ALTER TABLE movie DROP CONSTRAINT fixture_fail_write");
        }
        var result = capture.sync(USER, request);
        assertEquals("created", result.path("operation").asString());
        assertEquals(result, capture.sync(USER, request));
    }

    @Test
    void 下载时其他入口先建档只更新状态并清理未绑定附件() {
        var request = request("completed");
        request.putObject("metadata").put("title", "页面标题").put("coverImgUrl", COVER);
        doAnswer(call -> {
                    assertIdle();
                    jdbc.update("INSERT INTO movie(id,user_id,url,title,type) VALUES(?,?,?,'个人片名',1)", USER, USER, URL);
                    return image("png");
                })
                .when(downloader)
                .downloadDouban(COVER);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(USER);
            var result = capture.sync(USER, request);
            assertEquals("updated", result.path("operation").asString());
            assertEquals("个人片名", jdbc.queryForObject("SELECT title FROM movie WHERE user_id=?", String.class, USER));
            assertEquals(
                    0,
                    jdbc.queryForObject(
                            "SELECT count(*) FROM attachment WHERE user_id=? AND is_deleted=0", Integer.class, USER));
        }
    }

    @Test
    void 对象存储失败仍保存观影状态并重放警告() throws Exception {
        var request = request("completed");
        request.putObject("metadata").put("title", "测试影片").put("coverImgUrl", COVER);
        doAnswer(call -> {
                    assertIdle();
                    throw new IllegalStateException("模拟存储不可用");
                })
                .when(minio)
                .putObject(anyString(), anyString(), any(), anyLong(), anyString());
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(USER);
            var result = capture.sync(USER, request);
            assertEquals("created", result.path("operation").asString());
            assertFalse(result.path("warnings").isEmpty());
            assertEquals(result, capture.sync(USER, request));
            assertEquals(
                    "completed", jdbc.queryForObject("SELECT status FROM movie WHERE user_id=?", String.class, USER));
            assertEquals(
                    "FAILED",
                    jdbc.queryForObject("SELECT state FROM external_resource WHERE create_user=?", String.class, USER));
            assertEquals(
                    0, jdbc.queryForObject("SELECT count(*) FROM attachment WHERE user_id=?", Integer.class, USER));
            verify(downloader).downloadDouban(COVER);
        }
    }

    @Test
    void 电影保存失败回滚个人附件但保留共享资源() {
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(USER);
            var movie = new MovieReq();
            movie.setType(1);
            movie.setCoverImgUrl(COVER);
            assertThrows(DataIntegrityViolationException.class, () -> movies.saveRecord(movie));
            assertEquals(
                    0, jdbc.queryForObject("SELECT count(*) FROM attachment WHERE user_id=?", Integer.class, USER));
            assertEquals(
                    1,
                    jdbc.queryForObject(
                            "SELECT count(*) FROM external_resource WHERE create_user=? AND state='READY'",
                            Integer.class,
                            USER));
        }
    }

    @Test
    void 书影直接保存远程封面在事务外下载且各自绑定() {
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(USER);
            var book = new ReadRecordReq();
            book.setTitle("阅读");
            book.setCoverImgUrl("https://img1.doubanio.com/view/subject/l/public/s92200801.jpg");
            var movie = new MovieReq();
            movie.setType(1);
            movie.setTitle("电影");
            movie.setCoverImgUrl(COVER);
            var bookId = books.saveRecord(book);
            var movieId = movies.saveRecord(movie);
            assertEquals(
                    2,
                    jdbc.queryForObject(
                            "SELECT count(*) FROM attachment WHERE user_id=? AND biz_id IN (?,?)",
                            Integer.class,
                            USER,
                            bookId,
                            movieId));
            var bookUpdate = new ReadRecordReq();
            bookUpdate.setId(bookId);
            bookUpdate.setCoverImgUrl("https://img1.doubanio.com/view/subject/l/public/s92200802.jpg");
            books.updateRecord(bookUpdate);
            var movieUpdate = new MovieReq();
            movieUpdate.setId(movieId);
            movieUpdate.setCoverImgUrl("https://img1.doubanio.com/view/photo/l/public/p92200802.jpg");
            movies.updateRecord(movieUpdate);
            assertEquals(
                    2,
                    jdbc.queryForObject(
                            "SELECT count(*) FROM attachment WHERE user_id=? AND biz_id IN (?,?)",
                            Integer.class,
                            USER,
                            bookId,
                            movieId));
            assertNotEquals(book.getFileId(), bookUpdate.getFileId());
            assertNotEquals(movie.getFileId(), movieUpdate.getFileId());
            verify(downloader, times(4)).downloadDouban(anyString());
        }
    }
}
