package top.aiolife.record.api;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.List;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import top.aiolife.core.ApiRequestFixtures;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.mapper.IHonorRecordMapper;
import top.aiolife.record.pojo.entity.HonorRecordEntity;
import top.aiolife.record.pojo.req.HonorRecordUpdateReq;
import top.aiolife.record.service.impl.AttachmentServiceImpl;
import top.aiolife.record.service.impl.HonorRecordServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static top.aiolife.support.AttachmentTestFixtures.key;

/** 在独立 H2 中执行真实 Mapper SQL 和事务，不连接用户数据库或 MinIO。 */
class HonorAttachmentPersistenceTest {
    private JdbcTemplate jdbc;
    private HonorRecordController controller;
    private MockedStatic<StpUtil> stpUtil;

    @BeforeEach
    void setUp() throws Exception {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL(
                "jdbc:h2:mem:honor_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE honor_record (
                    id BIGINT PRIMARY KEY, user_id BIGINT, title VARCHAR(255), description VARCHAR(255),
                    honor_date DATE, issuer VARCHAR(255), level VARCHAR(50), category_id BIGINT,
                    custom_category VARCHAR(255), tags VARCHAR(255), is_top INT, is_public INT, sort_order INT,
                    create_user BIGINT, update_user BIGINT, create_time TIMESTAMP, update_time TIMESTAMP,
                    is_deleted INT DEFAULT 0)
                """);
        top.aiolife.support.AttachmentTestFixtures.create(jdbc);
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(IHonorRecordMapper.class);
        configuration.addMapper(IAttachmentMapper.class);
        configuration.addMapper(top.aiolife.system.mapper.StorageObjectMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        var session = new SqlSessionTemplate(factory.getObject());
        var honorMapper = session.getMapper(IHonorRecordMapper.class);
        var files = new AttachmentServiceImpl(
                mock(MinioUtil.class),
                org.mockito.Mockito.mock(top.aiolife.record.service.VideoCoverStorage.class),
                session.getMapper(top.aiolife.system.mapper.StorageObjectMapper.class),
                org.mockito.Mockito.mock(top.aiolife.record.service.ExternalResourceService.class));
        ReflectionTestUtils.setField(files, "baseMapper", session.getMapper(IAttachmentMapper.class));
        var honors = new HonorRecordServiceImpl(files);
        ReflectionTestUtils.setField(honors, "baseMapper", honorMapper);
        var proxy = new ProxyFactory(honors);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(new DataSourceTransactionManager(source));
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(interceptor);
        controller = new HonorRecordController((top.aiolife.record.service.IHonorRecordService) proxy.getProxy());
        stpUtil = mockStatic(StpUtil.class);
        stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
        jdbc.update("INSERT INTO honor_record (id, user_id, title) VALUES (100, 1, '原始荣誉')");
        addFile("first", 1L, "honor_record", 100L);
        addFile("second", 1L, "honor_record", 100L);
    }

    @AfterEach
    void tearDown() {
        if (stpUtil != null) {
            stpUtil.close();
        }
        if (jdbc != null) {
            jdbc.execute("DROP ALL OBJECTS");
        }
    }

    @Test
    void update_部分删除后重新查询只返回保留附件() {
        save(List.of("second"));
        assertEquals(List.of(key("second")), attachmentIds());
        assertNull(bizId("first"));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT is_deleted FROM attachment WHERE file_key = ?", Integer.class, key("first")));
    }

    @Test
    void update_空列表清空所有附件且重复保存仍为空() {
        save(List.of());
        save(List.of());
        assertEquals(List.of(), attachmentIds());
        assertNull(bizId("first"));
        assertNull(bizId("second"));
    }

    @Test
    void update_未传附件字段保留原有关联() {
        save(null);
        assertEquals(expectedKeys("first", "second"), attachmentIds());
    }

    @Test
    void update_替换时解绑旧附件并绑定新上传附件() {
        addFile("new", 1L, "honor_record", null);
        save(List.of("second", "new"));
        assertEquals(expectedKeys("new", "second"), attachmentIds());
        assertNull(bizId("first"));
        assertEquals(100L, bizId("new"));
    }

    @Test
    void update_清空只影响当前用户当前荣誉的附件() {
        addFile("other-honor", 1L, "honor_record", 101L);
        addFile("other-user", 2L, "honor_record", 100L);
        addFile("other-type", 1L, "device", 100L);
        addFile("deleted", 1L, "honor_record", 100L);
        jdbc.update("UPDATE attachment SET is_deleted = 1 WHERE file_key = ?", key("deleted"));
        save(List.of());
        assertNull(bizId("first"));
        assertEquals(101L, bizId("other-honor"));
        assertEquals(100L, bizId("other-user"));
        assertEquals(100L, bizId("other-type"));
        assertEquals(100L, bizId("deleted"));
    }

    @Test
    void update_无权修改荣誉时不改变附件() {
        jdbc.update("UPDATE honor_record SET user_id = 2 WHERE id = 100");
        assertThrows(IllegalArgumentException.class, () -> save(List.of()));
        assertEquals(100L, bizId("first"));
        assertEquals(100L, bizId("second"));
    }

    @Test
    void update_绑定失败时回滚荣誉修改和附件解绑() {
        addFile("bank-cover", 1L, "bank_card_face", null);
        assertThrows(IllegalArgumentException.class, () -> save(List.of("bank-cover")));
        assertEquals(expectedKeys("first", "second"), attachmentIds());
        assertEquals("原始荣誉", jdbc.queryForObject("SELECT title FROM honor_record WHERE id = 100", String.class));
    }

    @Test
    void 取消分类并设为私密时保留现有附件() {
        jdbc.update("UPDATE honor_record SET category_id=11, is_public=1 WHERE id=100");
        var update = new HonorRecordUpdateReq();
        update.setId(100L);
        update.setCategoryId(null);
        update.setIsPublic(0);
        var result = controller.updateHonorRecord("1", update).getData();
        assertNull(result.getCategoryId());
        assertEquals(0, result.getIsPublic());
        assertEquals("原始荣誉", result.getTitle());
        assertEquals(expectedKeys("first", "second"), attachmentIds());
    }

    private void save(List<String> fileIds) {
        var request = new HonorRecordEntity();
        request.setId(100L);
        request.setTitle("更新后的荣誉");
        request.setFileIds(
                fileIds == null
                        ? null
                        : fileIds.stream()
                                .map(top.aiolife.support.AttachmentTestFixtures::key)
                                .toList());
        assertEquals(
                0,
                controller
                        .updateHonorRecord("1", ApiRequestFixtures.request(request, HonorRecordUpdateReq.class))
                        .getCode());
    }

    private List<String> expectedKeys(String first, String second) {
        return List.of(key(first), key(second)).stream().sorted().toList();
    }

    private List<String> attachmentIds() {
        return controller.getHonorRecord("1", "100").getData().getFiles().stream()
                .map(file -> file.getId())
                .sorted()
                .toList();
    }

    private Long bizId(String fileId) {
        return jdbc.queryForObject("SELECT biz_id FROM attachment WHERE file_key = ?", Long.class, key(fileId));
    }

    private void addFile(String id, Long userId, String bizType, Long bizId) {
        jdbc.update(
                "INSERT INTO attachment (file_key, create_user, user_id, biz_type, biz_id) VALUES (?, ?, ?, ?, ?)",
                key(id),
                userId,
                userId,
                bizType,
                bizId);
    }
}
