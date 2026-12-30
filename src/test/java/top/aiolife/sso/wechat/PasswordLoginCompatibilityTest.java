package top.aiolife.sso.wechat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.record.service.IMailService;
import top.aiolife.sso.api.UserCenterController;
import top.aiolife.sso.mapper.LoginLogMapper;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.LoginLogEntity;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.req.ChangePasswordReq;
import top.aiolife.sso.pojo.req.LoginReq;
import top.aiolife.sso.pojo.req.RegisterReq;
import top.aiolife.sso.pojo.req.ResetPasswordReq;
import top.aiolife.sso.service.AuthAttemptStore;
import top.aiolife.sso.service.AuthAttemptStore.EmailPurpose;
import top.aiolife.sso.service.LegalPolicyService;
import top.aiolife.sso.service.LoginSessionService;
import top.aiolife.sso.service.impl.UserServiceImpl;
import top.aiolife.sso.util.PasswordUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@ExtendWith(MockitoExtension.class)
class PasswordLoginCompatibilityTest {
    @Mock
    UserMapper users;

    @Mock
    LoginLogMapper logs;

    @Mock
    LoginSessionService sessions;

    @Mock
    AuthAttemptStore authAttempts;

    @Mock
    IMailService mail;

    @InjectMocks
    UserServiceImpl service;

    @Test
    void 微信无密码账号不能密码登录且不会空指针() {
        when(users.selectOne(any())).thenReturn(new UserEntity());
        LoginReq request = new LoginReq();
        request.setUsername("u_test");
        request.setPassword("anything");
        var error = assertThrows(RuntimeException.class, () -> service.login(request, "ip"));
        assertEquals("用户名或密码错误", error.getMessage());
        verifyNoInteractions(sessions);
    }

    @Test
    void 原账号密码验证通过后使用公共会话签发() {
        UserEntity user = new UserEntity();
        user.setPassword(PasswordUtil.hashPassword("password"));
        when(users.selectOne(any())).thenReturn(user);
        LoginReq request = new LoginReq();
        request.setUsername("old");
        request.setPassword("password");
        var attempt = new AuthAttemptStore.LoginAttempt("account", "account-ip", "attempt");
        when(authAttempts.reserveLogin("old", "ip")).thenReturn(attempt);
        service.login(request, "ip");
        var calls = inOrder(authAttempts, users, sessions);
        calls.verify(authAttempts).reserveLogin("old", "ip");
        calls.verify(users).selectOne(any());
        calls.verify(authAttempts).releaseSuccessfulLogin(attempt);
        calls.verify(sessions).complete(user, "ip", true);
    }

    @Test
    void 登录限流在查库和会话签发之前执行() {
        when(authAttempts.reserveLogin("blocked", "192.0.2.1"))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS));
        var request = new LoginReq();
        request.setUsername("blocked");
        request.setPassword("password");
        assertEquals(
                HttpStatus.TOO_MANY_REQUESTS,
                assertThrows(ResponseStatusException.class, () -> service.login(request, "192.0.2.1"))
                        .getStatusCode());
        verifyNoInteractions(users, logs, sessions);
    }

    @Test
    void 无密码账号修改密码返回明确业务错误() {
        when(users.selectById(1L)).thenReturn(new UserEntity());
        var error = assertThrows(RuntimeException.class, () -> service.changePassword(1L, new ChangePasswordReq()));
        assertTrue(error.getMessage().contains("尚未设置密码"));
    }

    @Test
    void 修改密码验证旧bcrypt并写入新bcrypt() {
        UserEntity user = new UserEntity();
        user.setPassword(PasswordUtil.hashPassword("old-password"));
        String initialHash = user.getPassword();
        when(users.selectById(1L)).thenReturn(user);
        var req = new ChangePasswordReq();
        req.setOldPassword("wrong");
        req.setNewPassword("new-password");
        assertThrows(RuntimeException.class, () -> service.changePassword(1L, req));
        verify(users, never()).replacePassword(anyLong(), any(), any(), any());
        req.setOldPassword("old-password");
        when(users.replacePassword(eq(1L), eq(initialHash), anyString(), any())).thenReturn(1, 0);
        service.changePassword(1L, req);
        var replacement = ArgumentCaptor.forClass(String.class);
        verify(users).replacePassword(eq(1L), eq(initialHash), replacement.capture(), notNull());
        assertTrue(PasswordUtil.matches("new-password", replacement.getValue()));
        assertFalse(PasswordUtil.matches("old-password", replacement.getValue()));
        assertEquals(initialHash, user.getPassword());
        assertThrows(IllegalStateException.class, () -> service.changePassword(1L, req));
        verify(users, never()).updateById(any(UserEntity.class));
    }

    @Test
    void 注册及管理员创建账号都只保存bcrypt() {
        var req = new RegisterReq();
        req.setUsername("new-user");
        req.setEmail("bcrypt@example.com");
        req.setPassword("register-password");
        req.setCode("123456");
        req.setAgreedPolicy(true);
        req.setPolicyVersion(LegalPolicyService.VERSION);
        service.register(req);
        verify(authAttempts).consumeEmailCode(EmailPurpose.REGISTER, "bcrypt@example.com", "123456");
        var created = ArgumentCaptor.forClass(UserEntity.class);
        verify(users).insert(created.capture());
        assertTrue(PasswordUtil.matches("register-password", created.getValue().getPassword()));

        var adminCreated = new UserEntity();
        adminCreated.setPassword("admin-created-password");
        service.addUser(adminCreated, null);
        assertTrue(PasswordUtil.matches("admin-created-password", adminCreated.getPassword()));
        verify(users).insert(adminCreated);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t", "　"})
    void testAddUser_空白密码拒绝建号(String password) {
        var user = new UserEntity();
        user.setPassword(password);

        var error = assertThrows(IllegalArgumentException.class, () -> service.addUser(user, null));

        assertEquals("密码不能为空", error.getMessage());
        verifyNoInteractions(users);
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "admin"})
    void testAddUser_建号接口对两种角色均要求密码(String role) throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new UserCenterController(service))
                .setControllerAdvice(new ExceptionHandle())
                .build();
        for (String passwordField :
                new String[] {"", ",\"password\":null", ",\"password\":\"\"", ",\"password\":\"   \""}) {
            mvc.perform(post("/user-center")
                            .contentType("application/json")
                            .content("{\"role\":\"" + role + "\"" + passwordField + "}"))
                    .andExpect(jsonPath("$.message").value("密码不能为空"));
        }
        verifyNoInteractions(users);

        mvc.perform(post("/user-center")
                        .contentType("application/json")
                        .content("{\"role\":\"" + role + "\",\"password\":\"test-password\"}"))
                .andExpect(jsonPath("$.code").value(0));
        var created = ArgumentCaptor.forClass(UserEntity.class);
        verify(users).insert(created.capture());
        assertEquals(role, created.getValue().getRole());
        assertTrue(PasswordUtil.matches("test-password", created.getValue().getPassword()));
    }

    @Test
    void 超长新密码不会消耗注册或重置验证码() {
        var register = new RegisterReq();
        register.setPassword("a".repeat(73));
        var reset = new ResetPasswordReq();
        reset.setPassword("中".repeat(25));
        assertThrows(IllegalArgumentException.class, () -> service.register(register));
        assertThrows(IllegalArgumentException.class, () -> service.resetPassword(reset));
        verifyNoInteractions(authAttempts, users);
    }

    @Test
    void 无密码账号补绑邮箱后仍须微信验证首次设密() {
        var user = new UserEntity();
        user.setEmail("owner@example.com");
        when(users.selectOne(any())).thenReturn(user);
        assertThrows(IllegalArgumentException.class, () -> service.sendResetPasswordCode(user.getEmail(), "ip"));
        var request = new ResetPasswordReq();
        request.setEmail(user.getEmail());
        request.setPassword("valid-password");
        assertThrows(IllegalArgumentException.class, () -> service.resetPassword(request));
        verifyNoInteractions(mail, authAttempts);
    }

    @Test
    void 找回密码仅向账号已绑定地址发送验证码() {
        var user = new UserEntity();
        user.setEmail("Owner@example.com");
        user.setPassword("existing-hash");
        when(users.selectOne(any())).thenReturn(user);
        when(authAttempts.issueEmailCode(EmailPurpose.RESET_PASSWORD, user.getEmail(), "192.0.2.1"))
                .thenReturn("012345");
        service.sendResetPasswordCode("owner@example.com", "192.0.2.1");
        verify(mail).sendSimpleEmail(user.getEmail(), "重置密码验证码", "您的验证码是：012345，有效期5分钟。", "reset_pwd", "192.0.2.1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "noPassword", "wrongPassword"})
    void 失败登录保留审计但不保存用户输入密码(String scenario) {
        UserEntity user = null;
        if (!scenario.equals("missing")) {
            user = new UserEntity();
            if (scenario.equals("wrongPassword")) {
                user.setPassword(PasswordUtil.hashPassword("actual-password"));
            }
        }
        when(users.selectOne(any())).thenReturn(user);
        var request = new LoginReq();
        request.setUsername("u_test");
        request.setPassword("test-only-secret");
        assertThrows(RuntimeException.class, () -> service.login(request, "127.0.0.1"));
        var audit = ArgumentCaptor.forClass(LoginLogEntity.class);
        verify(logs).insert(audit.capture());
        assertFalse(JsonConfig.apiMapper().valueToTree(audit.getValue()).has("password"));
        assertEquals("u_test", audit.getValue().getUsername());
        assertEquals("127.0.0.1", audit.getValue().getClientIp());
        verify(authAttempts).reserveLogin("u_test", "127.0.0.1");
        verifyNoMoreInteractions(authAttempts);
        verifyNoInteractions(sessions);
    }
}
