package top.aiolife.sso.service;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.validation.Validation;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.service.IMailService;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.mapper.ApiKeyMapper;
import top.aiolife.sso.mapper.LoginLogMapper;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.req.SaveSecondaryLockMenusReq;
import top.aiolife.sso.service.AuthAttemptStore.EmailPurpose;
import top.aiolife.sso.service.impl.UserServiceImpl;
import top.aiolife.sso.util.PasswordUtil;
import top.aiolife.sso.util.SecondaryLockSession;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.notNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SecondaryPasswordTest {
    private SecondaryLockMenuResolver menus;
    private UserMapper mapper;
    private RedisUtil redis;
    private UserServiceImpl service;
    private AuthAttemptStore authAttempts;
    private UserEntity user;
    private MockedStatic<StpUtil> session;

    @BeforeEach
    void setup() {
        session = mockStatic(StpUtil.class);
        session.when(StpUtil::getTokenValue).thenReturn("session-a");
        mapper = mock(UserMapper.class);
        redis = mock(RedisUtil.class);
        authAttempts = mock(AuthAttemptStore.class);
        menus = mock(SecondaryLockMenuResolver.class);
        when(menus.findMatchedPaths(1L, "/finance")).thenReturn(Set.of("/finance"));
        service = new UserServiceImpl(
                mapper,
                mock(ApiKeyMapper.class),
                mock(LoginSessionService.class),
                mock(LoginLogMapper.class),
                mock(IMailService.class),
                redis,
                mock(UserSecondaryLockMenuMapper.class),
                menus,
                mock(UserAvatarFileService.class),
                authAttempts,
                mock(UsernameChangeService.class),
                mock(UserProfileCache.class));
        user = new UserEntity();
        user.setId(1L);
        user.setEmail("fixture@example.com");
        when(mapper.selectById(1L)).thenReturn(user);
        when(mapper.selectForAuthUpdate(1L)).thenReturn(user);
        when(mapper.replaceSecondaryPassword(eq(1L), any(), anyString(), notNull()))
                .thenAnswer(call -> {
                    assertEquals(user.getSecondaryPassword(), call.getArgument(1, String.class));
                    user.setSecondaryPassword(call.getArgument(2, String.class));
                    return 1;
                });
    }

    @Test
    void 只恢复当前会话仍有效的原始菜单锁且不续期() {
        var paths = List.of("/relationship", "/record", "/expired", "/missing", "/permanent", "/invalid");
        when(menus.getLockedPaths(1L)).thenReturn(new LinkedHashSet<>(paths));
        var keys = paths.stream()
                .map(path -> SecondaryLockSession.unlockKey(1L, SecondaryLockSession.hash("session-a"), path))
                .toList();
        when(redis.remainingMillis(keys)).thenReturn(List.of(12345L, 1800000L, 0L, -2L, -1L, 1800001L));
        assertEquals(Map.of("/relationship", 12345, "/record", 1800000), service.getSecondaryUnlocks(1L));
        verify(redis).remainingMillis(keys);
        verifyNoMoreInteractions(redis);
        session.when(StpUtil::getTokenValue).thenReturn(null);
        assertTrue(service.getSecondaryUnlocks(1L).isEmpty());
        verifyNoMoreInteractions(redis);
    }

    @AfterEach
    void closeSession() {
        session.close();
        verify(mapper, never()).updateById(any(UserEntity.class));
    }

    @Test
    void 设置和重置拒绝少于四位非数字和空值且不消耗验证码() {
        for (String invalid : new String[] {null, "", "123", "1234a", " 1234", "１２３４", "1234\n", "0".repeat(73)}) {
            assertThrows(IllegalArgumentException.class, () -> service.setSecondaryPassword(1L, invalid, null));
            assertThrows(IllegalArgumentException.class, () -> service.resetSecondaryPassword(1L, "123456", invalid));
        }
        verify(mapper, never()).replaceSecondaryPassword(anyLong(), any(), any(), any());
        verifyNoInteractions(redis, authAttempts);
    }

    @Test
    void 数字密码保留前导零且支持到72位() {
        for (String value : new String[] {"0012", "0".repeat(72)}) {
            user.setSecondaryPassword(null);
            service.setSecondaryPassword(1L, value, null);
            assertTrue(PasswordUtil.matches(value, user.getSecondaryPassword()));
            assertDoesNotThrow(() -> service.verifySecondaryPassword(1L, value, "/finance"));
        }
    }

    @Test
    void 字母旧密码不能解锁修改或保存菜单锁() {
        user.setSecondaryPassword(PasswordUtil.hashPassword("legacy-password"));
        for (String invalid : new String[] {"legacy-password", "123", "１２３４", "1234a"}) {
            assertThrows(
                    IllegalArgumentException.class, () -> service.verifySecondaryPassword(1L, invalid, "/finance"));
            assertThrows(IllegalArgumentException.class, () -> service.setSecondaryPassword(1L, "0012", invalid));
            assertThrows(IllegalArgumentException.class, () -> service.saveSecondaryLockMenus(1L, List.of(), invalid));
        }
        verify(mapper, never()).replaceSecondaryPassword(anyLong(), any(), any(), any());
        verifyNoInteractions(redis);
    }

    @Test
    void 修改数字密码仍受失败次数限制() {
        user.setSecondaryPassword(PasswordUtil.hashPassword("0011"));
        assertThrows(RuntimeException.class, () -> service.setSecondaryPassword(1L, "0012", "9999"));
        verify(mapper, never()).replaceSecondaryPassword(anyLong(), any(), any(), any());
        when(redis.get(SecondaryLockInterceptor.failCountKey(1L))).thenReturn("5");
        assertThrows(RuntimeException.class, () -> service.setSecondaryPassword(1L, "0012", "0011"));
        when(redis.get(SecondaryLockInterceptor.failCountKey(1L))).thenReturn(null);
        service.setSecondaryPassword(1L, "0012", "0011");
        assertTrue(PasswordUtil.matches("0012", user.getSecondaryPassword()));
    }

    @Test
    void 首次设置二级密码并发冲突不能返回成功() {
        doReturn(0).when(mapper).replaceSecondaryPassword(eq(1L), isNull(), anyString(), notNull());
        assertThrows(IllegalStateException.class, () -> service.setSecondaryPassword(1L, "0012", null));
    }

    @Test
    void 邮箱找回正确验证码才设置数字密码() {
        doThrow(new IllegalArgumentException("验证码错误或已过期"))
                .when(authAttempts)
                .consumeEmailCode(EmailPurpose.RESET_SECONDARY_PASSWORD, "fixture@example.com", "bad");
        assertThrows(RuntimeException.class, () -> service.resetSecondaryPassword(1L, "bad", "0012"));
        verify(mapper, never()).replaceSecondaryPassword(anyLong(), any(), any(), any());
        service.resetSecondaryPassword(1L, "123456", "0012");
        assertTrue(PasswordUtil.matches("0012", user.getSecondaryPassword()));
        verify(authAttempts).consumeEmailCode(EmailPurpose.RESET_SECONDARY_PASSWORD, "fixture@example.com", "123456");
    }

    @Test
    void 菜单锁完整替换必须提交列表且允许显式清空() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var request = new SaveSecondaryLockMenusReq();
            assertFalse(validator.validateProperty(request, "menuIds").isEmpty());
            request.setMenuIds(List.of(0L));
            assertFalse(validator.validateProperty(request, "menuIds").isEmpty());
            request.setMenuIds(List.of());
            assertTrue(validator.validateProperty(request, "menuIds").isEmpty());
        }
    }
}
