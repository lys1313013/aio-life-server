package top.aiolife.sso.service;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import top.aiolife.bankcard.mapper.BankCardFileMapper;
import top.aiolife.config.SaTokenConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.mapper.IBVideoMapper;
import top.aiolife.record.service.FilePreviewGuard;
import top.aiolife.record.service.IMailService;
import top.aiolife.sso.api.UserCenterController;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.mapper.ApiKeyMapper;
import top.aiolife.sso.mapper.LoginLogMapper;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.req.ResetPasswordReq;
import top.aiolife.sso.pojo.req.UserUpdateReq;
import top.aiolife.sso.service.AuthAttemptStore.EmailPurpose;
import top.aiolife.sso.service.impl.ApiKeyServiceImpl;
import top.aiolife.sso.service.impl.UserServiceImpl;
import top.aiolife.sso.util.PasswordUtil;
import top.aiolife.support.SaTokenServletFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 真实 Mapper、事务、Sa-Token 和生产拦截器；H2 与内存会话隔离外部服务。 */
class CredentialRevocationTest {
    private final SaTokenServletFixture servlet = new SaTokenServletFixture();
    private final StpLogic previousLogic = StpUtil.getStpLogic();
    private final SaTokenDao previousDao = SaManager.getSaTokenDao();
    private SaTokenDaoDefaultImpl sessionDao;
    private JdbcTemplate jdbc;
    private UserServiceImpl users;
    private UserMapper userMapper;
    private AuthAttemptStore authAttempts;
    private MockMvc mvc;

    @BeforeEach
    void setup() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:revoke_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE sys_user (policy_version VARCHAR(32), policy_accepted_at TIMESTAMP, erasure_requested_at TIMESTAMP, erasure_retry_at TIMESTAMP,
                    id BIGINT PRIMARY KEY, username VARCHAR(255), password VARCHAR(255),
                    secondary_password VARCHAR(255), nickname VARCHAR(255),
                    email VARCHAR(255), phone_country_code VARCHAR(32), phone VARCHAR(64),
                    phone_verified_at TIMESTAMP, wechat_openid VARCHAR(255), wechat_unionid VARCHAR(255),
                    role VARCHAR(255), introduction VARCHAR(255), is_deleted INT DEFAULT 0, last_active_at TIMESTAMP,
                    create_user BIGINT, update_user BIGINT, create_time TIMESTAMP, update_time TIMESTAMP)
                """);
        jdbc.execute("""
                CREATE TABLE api_key (
                    id BIGINT PRIMARY KEY, user_id BIGINT, api_key_hash VARCHAR(64), key_prefix VARCHAR(16), remark VARCHAR(255),
                    expired_at TIMESTAMP, create_user BIGINT, update_user BIGINT, create_time TIMESTAMP,
                    update_time TIMESTAMP, is_deleted INT DEFAULT 0)
                """);
        jdbc.update(
                "INSERT INTO sys_user (id, email, password) VALUES (1, 'one@example.com', ?), (2, 'two@example.com', ?)",
                PasswordUtil.hashPassword("old-password"),
                PasswordUtil.hashPassword("old-password"));
        jdbc.update(
                "INSERT INTO api_key (id, user_id, api_key_hash, key_prefix) VALUES (11, 1, ?, 'ak-one'), (12, 1, ?, 'ak-one-extra'), (21, 2, ?, 'ak-two')",
                DigestUtil.sha256Hex("api-key:v1:ak-one"),
                DigestUtil.sha256Hex("api-key:v1:ak-one-extra"),
                DigestUtil.sha256Hex("api-key:v1:ak-two"));
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(UserMapper.class);
        configuration.addMapper(ApiKeyMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        var session = new SqlSessionTemplate(factory.getObject());
        userMapper = session.getMapper(UserMapper.class);
        var apiKeyMapper = session.getMapper(ApiKeyMapper.class);
        authAttempts = mock(AuthAttemptStore.class);
        var implementation = new UserServiceImpl(
                userMapper,
                apiKeyMapper,
                mock(LoginSessionService.class),
                mock(LoginLogMapper.class),
                mock(IMailService.class),
                mock(RedisUtil.class),
                mock(UserSecondaryLockMenuMapper.class),
                mock(SecondaryLockMenuResolver.class),
                mock(UserAvatarFileService.class),
                authAttempts,
                mock(UsernameChangeService.class),
                mock(UserProfileCache.class));
        var proxy = new ProxyFactory(implementation);
        proxy.setProxyTargetClass(true);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(new DataSourceTransactionManager(source));
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(interceptor);
        users = (UserServiceImpl) proxy.getProxy();

        sessionDao = new SaTokenDaoDefaultImpl();
        SaManager.setSaTokenDao(sessionDao);
        StpUtil.setStpLogic(new StpLogic("login")
                .setConfig(new cn.dev33.satoken.config.SaTokenConfig()
                        .setTokenName("Authorization")
                        .setTokenPrefix("Bearer")
                        .setIsShare(false)
                        .setIsConcurrent(true)));
        var accountGuard = new AccountStatusGuard(userMapper);
        var keys = new ApiKeyServiceImpl();
        ReflectionTestUtils.setField(keys, "baseMapper", apiKeyMapper);
        var apiKeyInterceptor = new ApiKeyInterceptor(keys, mock(IApiKeyLogService.class), accountGuard);
        var locks = mock(SecondaryLockInterceptor.class);
        var lastActive = mock(UserLastActiveInterceptor.class);
        when(locks.preHandle(any(), any(), any())).thenReturn(true);
        when(lastActive.preHandle(any(), any(), any())).thenReturn(true);
        var registry = new TestRegistry();
        new SaTokenConfig(apiKeyInterceptor, locks, lastActive, accountGuard).addInterceptors(registry);
        var files = new FilePreviewGuard(
                mock(BankCardFileMapper.class),
                accountGuard,
                mock(IBVideoMapper.class),
                org.mockito.Mockito.mock(top.aiolife.record.mapper.AttachmentBusinessMapper.class));
        mvc = MockMvcBuilders.standaloneSetup(new ProbeController(files))
                .addFilters(servlet.install())
                .setControllerAdvice(new ExceptionHandle())
                .addInterceptors(registry.interceptors())
                .build();
    }

    @AfterEach
    void cleanup() {
        StpUtil.setStpLogic(previousLogic);
        servlet.close();
        SaManager.setSaTokenDao(previousDao);
        if (sessionDao != null) {
            sessionDao.destroy();
        }
        if (jdbc != null) {
            jdbc.execute("DROP ALL OBJECTS");
        }
    }

    @Test
    void 删除账号撤销全部设备和密钥且不影响其他账号() throws Exception {
        String web = token(1, "web"), mobile = token(1, "mobile"), other = token(2, "web");
        assertAccess(web, 1);
        assertFileIdentity(web, "1");
        assertAccess("ak-one", 1);
        assertAccess("ak-one-extra", 1);
        users.deleteUser(1L);
        assertNull(StpUtil.getLoginIdByToken(web));
        assertNull(StpUtil.getLoginIdByToken(mobile));
        assertRejected(web);
        assertRejected(mobile);
        assertRejected("ak-one");
        assertRejected("ak-one-extra");
        assertEquals(
                2, jdbc.queryForObject("SELECT COUNT(*) FROM api_key WHERE user_id=1 AND is_deleted=1", Integer.class));
        assertAccess(other, 2);
        assertAccess("ak-two", 2);
        assertFileRejected(web);
    }

    @Test
    void 修改昵称保留其他管理员已调整的角色与登录名() {
        jdbc.update("UPDATE sys_user SET username='current-name', role='user' WHERE id=1");
        var request = new UserUpdateReq();
        request.setId(1L);
        request.setNickname("新昵称");
        new UserCenterController(users).update("2", request);

        var row = userMapper.selectById(1L);
        assertEquals("新昵称", row.getNickname());
        assertEquals("user", row.getRole());
        assertEquals("current-name", row.getUsername());
        assertEquals("one@example.com", row.getEmail());
    }

    @Test
    void 两种密码各自按旧值更新且不回写其他字段() {
        var snapshot = userMapper.selectById(1L);
        jdbc.update("UPDATE sys_user SET role='user', nickname='已修改' WHERE id=1");
        var now = LocalDateTime.of(2026, 1, 1, 12, 0);
        assertEquals(1, userMapper.replaceSecondaryPassword(1L, snapshot.getSecondaryPassword(), "second", now));
        assertEquals(1, userMapper.replacePassword(1L, snapshot.getPassword(), "first", now));
        assertEquals(0, userMapper.replaceSecondaryPassword(1L, null, "stale", now));
        assertEquals(0, userMapper.replacePassword(1L, snapshot.getPassword(), "stale", now));
        assertEquals(1, userMapper.replaceSecondaryPassword(1L, "second", "new-second", now));
        assertEquals(0, userMapper.replaceSecondaryPassword(1L, "second", "stale", now));

        var row = userMapper.selectById(1L);
        assertEquals("first", row.getPassword());
        assertEquals("new-second", row.getSecondaryPassword());
        assertEquals("user", row.getRole());
        assertEquals("已修改", row.getNickname());
        assertEquals(1L, row.getUpdateUser());
        assertEquals(now, row.getUpdateTime());
        jdbc.update("UPDATE sys_user SET is_deleted=1 WHERE id=1");
        assertEquals(0, userMapper.replacePassword(1L, "first", "stale", now));
        assertEquals(0, userMapper.replaceSecondaryPassword(1L, "new-second", "stale", now));
    }

    @Test
    void 密码找回撤销全部旧会话并允许新会话() throws Exception {
        String web = token(1, "web"), mobile = token(1, "mobile"), other = token(2, "web");
        users.resetPassword(resetRequest("123456"));
        assertRejected(web);
        assertRejected(mobile);
        assertNull(StpUtil.getLoginIdByToken(web));
        assertNull(StpUtil.getLoginIdByToken(mobile));
        assertFileRejected(web);
        var user = userMapper.selectById(1L);
        assertTrue(PasswordUtil.matches("new-password", user.getPassword()));
        assertAccess(token(1, "web"), 1);
        assertAccess(other, 2);
        verify(authAttempts).consumeEmailCode(EmailPurpose.RESET_PASSWORD, "one@example.com", "123456");
    }

    @Test
    void 验证码错误不更改密码或撤销会话() throws Exception {
        String web = token(1, "web");
        String password = userMapper.selectById(1L).getPassword();
        doThrow(new IllegalArgumentException("验证码错误或已过期"))
                .when(authAttempts)
                .consumeEmailCode(EmailPurpose.RESET_PASSWORD, "one@example.com", "wrong");
        assertThrows(RuntimeException.class, () -> users.resetPassword(resetRequest("wrong")));
        assertEquals(password, userMapper.selectById(1L).getPassword());
        assertAccess(web, 1);
    }

    @Test
    void 已删除账号的历史遗留会话和密钥也被认证入口拒绝() throws Exception {
        String web = token(1, "web");
        assertAccess(web, 1);
        jdbc.update("UPDATE sys_user SET is_deleted=1 WHERE id=1");
        assertNotNull(StpUtil.getLoginIdByToken(web));
        assertRejected(web);
        assertRejected("ak-one");
        assertFileRejected(web);
        assertAccess("ak-two", 2);
        // 重复删除仍可清理修复前遗留的凭据。
        users.deleteUser(1L);
        assertNull(StpUtil.getLoginIdByToken(web));
        assertEquals(
                0, jdbc.queryForObject("SELECT COUNT(*) FROM api_key WHERE user_id=1 AND is_deleted=0", Integer.class));
    }

    @Test
    void 撤销会话失败回滚账号和密钥删除() {
        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(() -> StpUtil.logout(1L)).thenThrow(new IllegalStateException("session store unavailable"));
            assertThrows(IllegalStateException.class, () -> users.deleteUser(1L));
        }
        assertNotNull(userMapper.selectById(1L));
        assertEquals(
                2, jdbc.queryForObject("SELECT COUNT(*) FROM api_key WHERE user_id=1 AND is_deleted=0", Integer.class));
    }

    @Test
    void 撤销会话失败不提交新密码() {
        String password = userMapper.selectById(1L).getPassword();
        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(() -> StpUtil.logout(1L)).thenThrow(new IllegalStateException("session store unavailable"));
            assertThrows(IllegalStateException.class, () -> users.resetPassword(resetRequest("123456")));
        }
        assertEquals(password, userMapper.selectById(1L).getPassword());
    }

    private String token(long id, String device) {
        var logic = StpUtil.getStpLogic();
        return logic.createLoginSession(id, logic.createSaLoginParameter().setDeviceType(device));
    }

    private ResetPasswordReq resetRequest(String code) {
        var request = new ResetPasswordReq();
        request.setEmail("one@example.com");
        request.setPassword("new-password");
        request.setCode(code);
        return request;
    }

    private void assertAccess(String credential, long id) throws Exception {
        mvc.perform(get("/credential-probe").header("Authorization", "Bearer " + credential))
                .andExpect(status().isOk())
                .andExpect(content().string(Long.toString(id)));
    }

    private void assertRejected(String credential) throws Exception {
        mvc.perform(get("/credential-probe").header("Authorization", "Bearer " + credential))
                .andExpect(status().isUnauthorized());
    }

    private void assertFileRejected(String token) throws Exception {
        assertFileIdentity(token, "anonymous");
    }

    private void assertFileIdentity(String token, String expected) throws Exception {
        mvc.perform(get("/file/preview/probe").param("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(content().string(expected));
        mvc.perform(get("/file/preview/probe").cookie(new Cookie("Authorization", "Bearer " + token)))
                .andExpect(status().isOk())
                .andExpect(content().string(expected));
        mvc.perform(get("/file/preview/probe").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().string(expected));
    }

    private static class TestRegistry extends InterceptorRegistry {
        HandlerInterceptor[] interceptors() {
            return getInterceptors().toArray(HandlerInterceptor[]::new);
        }
    }

    @Hidden
    @RestController
    private static class ProbeController {
        private final FilePreviewGuard files;

        ProbeController(FilePreviewGuard files) {
            this.files = files;
        }

        @GetMapping("/credential-probe")
        String user() {
            return Long.toString(StpUtil.getLoginIdAsLong());
        }

        @GetMapping("/file/preview/probe")
        String fileUser() {
            var identity = files.resolveIdentity();
            return identity == null ? "anonymous" : Long.toString(identity.userId());
        }
    }
}
