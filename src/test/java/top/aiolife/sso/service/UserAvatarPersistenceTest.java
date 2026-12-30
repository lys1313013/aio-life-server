package top.aiolife.sso.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.exc.InvalidNullException;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.service.IMailService;
import top.aiolife.sso.mapper.ApiKeyMapper;
import top.aiolife.sso.mapper.LoginLogMapper;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.req.UpdateUserReq;
import top.aiolife.sso.pojo.req.UserUpdateReq;
import top.aiolife.sso.service.impl.UserServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class UserAvatarPersistenceTest {
    private static final String ID = "a1b2c3d4-1234-4abc-8def-1234567890ab";
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private UserServiceImpl users;

    @BeforeEach
    void setup() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:avatar_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        top.aiolife.support.AttachmentTestFixtures.create(jdbc);
        jdbc.execute("""
            CREATE TABLE sys_user(policy_version VARCHAR(32), policy_accepted_at TIMESTAMP, erasure_requested_at TIMESTAMP, erasure_retry_at TIMESTAMP, id BIGINT PRIMARY KEY, username VARCHAR(255), password VARCHAR(255),
              secondary_password VARCHAR(255), nickname VARCHAR(255),
              email VARCHAR(255), phone_country_code VARCHAR(32), phone VARCHAR(64),
              phone_verified_at TIMESTAMP, wechat_openid VARCHAR(255), wechat_unionid VARCHAR(255), role VARCHAR(255),
              introduction VARCHAR(255), is_deleted INT DEFAULT 0, last_active_at TIMESTAMP,
              create_user BIGINT, update_user BIGINT, create_time TIMESTAMP, update_time TIMESTAMP)
            """);
        jdbc.update("INSERT INTO sys_user(id,nickname) VALUES(42,'fixture')");
        jdbc.update(
                "INSERT INTO attachment(id,file_key,user_id,create_user,biz_type,is_public) VALUES(1234567890123456789,?,42,42,'avatar',0)",
                ID);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(UserMapper.class);
        config.addMapper(IAttachmentMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(config);
        var session = new SqlSessionTemplate(factory.getObject());
        var minio = new MinioUtil();
        ReflectionTestUtils.setField(minio, "serveBaseUrl", "https://example.test/api");
        var avatars = new UserAvatarFileService(
                session.getMapper(IAttachmentMapper.class),
                minio,
                org.mockito.Mockito.mock(top.aiolife.record.service.VideoCoverStorage.class));
        users = new UserServiceImpl(
                session.getMapper(UserMapper.class),
                mock(ApiKeyMapper.class),
                mock(LoginSessionService.class),
                mock(LoginLogMapper.class),
                mock(IMailService.class),
                mock(RedisUtil.class),
                mock(UserSecondaryLockMenuMapper.class),
                mock(SecondaryLockMenuResolver.class),
                avatars,
                mock(AuthAttemptStore.class),
                mock(UsernameChangeService.class),
                new UserProfileCache(session.getMapper(UserMapper.class), avatars));
        tx = new TransactionTemplate(new DataSourceTransactionManager(source));
    }

    private UpdateUserReq avatar(String id) {
        var request = new UpdateUserReq();
        request.setAvatarFileId(id);
        return request;
    }

    private UserEntity update() {
        var e = new UserEntity();
        e.setId(42L);
        return e;
    }

    private String saved() {
        return jdbc.queryForObject(
                "SELECT (SELECT file_key FROM attachment WHERE biz_type='avatar' AND biz_id=42)", String.class);
    }

    @Test
    void 同一时间创建的用户按主键倒序显示() {
        jdbc.update("INSERT INTO sys_user(id,nickname) VALUES(43,'other')");
        jdbc.update("UPDATE sys_user SET create_time='2026-01-01 00:00:00'");
        try (var ignored = mockStatic(StpUtil.class)) {
            var rows = users.getUserList(new CommonQuery<>()).getItems();
            assertEquals(43L, rows.getFirst().getId());
            assertEquals(42L, rows.getLast().getId());
        }
    }

    @Test
    void 仅更新头像也能保存且两个查询接口返回ID与URL() {
        tx.executeWithoutResult(s -> users.updateUser(update(), avatar(ID)));
        assertEquals(ID, saved());
        assertEquals(ID, users.getUserInfo(42L).getAvatarFileId());
        assertEquals(
                "https://example.test/api/f/" + "a".repeat(64) + ".png",
                users.getUserInfo(42L).getAvatarUrl());
        assertEquals(ID, users.getUserBasicInfo(42L).getAvatarFileId());
        assertEquals(
                "https://example.test/api/f/" + "a".repeat(64) + ".png",
                users.getUserBasicInfo(42L).getAvatarUrl());
    }

    @Test
    void 用户列表按归属返回公开头像且不串用其他用户的头像() {
        jdbc.update("INSERT INTO sys_user(id,nickname) VALUES(43,'other')");
        tx.executeWithoutResult(s -> users.updateUser(update(), avatar(ID)));
        try (var ignored = mockStatic(StpUtil.class)) {
            var rows = users.getUserList(new CommonQuery<>()).getItems();
            assertEquals(2, rows.size());
            for (var row : rows) {
                assertEquals(
                        row.getId() == 42L ? "https://example.test/api/f/" + "a".repeat(64) + ".png" : null,
                        row.getAvatarUrl());
            }
            jdbc.update("UPDATE attachment SET biz_id=43 WHERE file_key=?", ID);
            assertTrue(users.getUserList(new CommonQuery<>()).getItems().stream()
                    .allMatch(row -> row.getAvatarUrl() == null));
            jdbc.update("UPDATE attachment SET biz_id=42, is_public=0 WHERE file_key=?", ID);
            assertTrue(users.getUserList(new CommonQuery<>()).getItems().stream()
                    .allMatch(row -> row.getAvatarUrl() == null));
        }
    }

    @Test
    void 缺省不变显式null解除关联且不删除文件() {
        tx.executeWithoutResult(s -> users.updateUser(update(), avatar(ID)));
        tx.executeWithoutResult(s -> users.updateUser(update(), new UpdateUserReq()));
        assertEquals(ID, saved());
        tx.executeWithoutResult(s -> users.updateUser(update(), avatar(null)));
        assertNull(saved());
        assertNull(users.getUserInfo(42L).getAvatarUrl());
        assertEquals(1, jdbc.update("DELETE FROM attachment WHERE file_key=?", ID));
    }

    @Test
    void 他人文件拒绝绑定且其他资料不被部分更新() {
        jdbc.update("UPDATE attachment SET user_id=99 WHERE file_key=?", ID);
        var e = update();
        e.setNickname("must-not-save");
        assertThrows(
                IllegalArgumentException.class, () -> tx.executeWithoutResult(s -> users.updateUser(e, avatar(ID))));
        assertNull(saved());
        assertEquals("fixture", jdbc.queryForObject("SELECT nickname FROM sys_user WHERE id=42", String.class));
    }

    @Test
    void 简介和管理员邮箱按字段出现情况清空() throws Exception {
        jdbc.update("UPDATE sys_user SET email='fixture@example.test', introduction='original' WHERE id=42");
        var json = JsonConfig.apiMapper();
        users.updateProfile(42L, json.readValue("{\"nickname\":\"新昵称\"}", UpdateUserReq.class));
        assertEquals("original", jdbc.queryForObject("SELECT introduction FROM sys_user WHERE id=42", String.class));
        users.updateProfile(42L, json.readValue("{\"introduction\":null}", UpdateUserReq.class));
        assertNull(jdbc.queryForObject("SELECT introduction FROM sys_user WHERE id=42", String.class));
        assertEquals("新昵称", jdbc.queryForObject("SELECT nickname FROM sys_user WHERE id=42", String.class));
        var admin = update();
        admin.setUpdateUser(43L);
        users.updateUser(admin, json.readValue("{\"id\":42,\"email\":null}", UserUpdateReq.class));
        assertNull(jdbc.queryForObject("SELECT email FROM sys_user WHERE id=42", String.class));
        assertThrows(InvalidNullException.class, () -> json.readValue("{\"nickname\":null}", UpdateUserReq.class));
    }
}
