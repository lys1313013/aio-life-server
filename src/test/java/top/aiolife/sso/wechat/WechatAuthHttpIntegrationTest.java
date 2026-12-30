package top.aiolife.sso.wechat;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.AioLifeMain;
import top.aiolife.record.service.IMailService;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.req.ChangeUsernameReq;
import top.aiolife.sso.pojo.req.UpdateUserReq;
import top.aiolife.sso.service.AuthAttemptStore;
import top.aiolife.sso.service.IUserService;
import top.aiolife.sso.service.UsernameChangeService;
import top.aiolife.sso.util.PasswordUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 真实路由、认证拦截器、PostgreSQL、Redis、Sa-Token 与 JSON；只模拟微信和邮件外部接口。 */
@ActiveProfiles("test")
@SpringBootTest(
        classes = AioLifeMain.class,
        properties = {
            "aio.life.neo4j.enabled=false",
            "aio.life.auth.wechat-mini.enabled=true",
            "aio.life.auth.wechat-mini.app-id=wx_fixture",
            "aio.life.auth.wechat-mini.app-secret=fixture",
            "aio.life.auth.wechat-mini.web-scan-enabled=true"
        })
@AutoConfigureMockMvc
@Transactional
class WechatAuthHttpIntegrationTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @MockitoBean
    WechatMiniClient client;

    @MockitoBean
    IMailService mail;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UsernameChangeService usernames;

    @Autowired
    UserMapper users;

    @Autowired
    IUserService userService;

    @Test
    void 普通实体更新不能还原旧账号且管理端不能绕过本人次数限制() {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        String old = "original_" + id, renamed = "renamed_" + id;
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES (?,?,?)", id, old, "fixture");
        UserEntity stale = users.selectById(id);
        usernames.change(id, new ChangeUsernameReq(old, renamed));
        stale.setNickname("updated");
        users.updateById(stale);
        assertEquals(renamed, usernames.status(id).accountUsername());
        assertEquals(1, usernames.status(id).remainingChanges());

        UserEntity adminEdit = new UserEntity();
        adminEdit.setId(id);
        adminEdit.setUsername(old);
        adminEdit.setUpdateUser(id);
        assertThrows(IllegalArgumentException.class, () -> userService.updateUser(adminEdit, new UpdateUserReq()));
        adminEdit.setUpdateUser(id - 1);
        userService.updateUser(adminEdit, new UpdateUserReq());
        // 再提交相同账号，只修改昵称，不应多记一次。
        adminEdit.setNickname("admin-edited");
        userService.updateUser(adminEdit, new UpdateUserReq());
        assertEquals(List.of(renamed, old), jdbc.queryForList("""
                SELECT new_username FROM username_change_log WHERE user_id=? ORDER BY change_time, id
                """, String.class, id));
        assertEquals(id - 1, jdbc.queryForObject("""
                SELECT create_user FROM username_change_log WHERE user_id=? AND old_username=? AND new_username=?
                """, Long.class, id, renamed, old));
        assertEquals(old, usernames.status(id).accountUsername());
        assertEquals(1, usernames.status(id).remainingChanges());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 管理员保存失败时回滚改名及明细且当年已有次数仍有效() {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        String original = "original_" + id;
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES (?,?,?)", id, original, "fixture");
        try {
            recordChange(id, "previous_" + id, original, LocalDateTime.now(ZoneId.of("Asia/Shanghai")));
            UserEntity edit = new UserEntity();
            edit.setId(id);
            edit.setUsername("admin_" + id);
            edit.setUpdateUser(id - 1);
            // 头像校验在账号更新和记录写入后执行，失败时两处写入都应回滚。
            var request = new UpdateUserReq();
            request.setAvatarFileId(UUID.randomUUID().toString());
            assertThrows(IllegalArgumentException.class, () -> userService.updateUser(edit, request));
            assertEquals(original, usernames.status(id).accountUsername());
            assertEquals(1, usernames.status(id).remainingChanges());
            assertEquals(
                    1,
                    jdbc.queryForObject("SELECT COUNT(*) FROM username_change_log WHERE user_id=?", Integer.class, id));
            assertEquals(
                    0,
                    usernames
                            .change(id, new ChangeUsernameReq(original, "self_" + id))
                            .remainingChanges());
        } finally {
            jdbc.update("DELETE FROM username_change_log WHERE user_id=?", id);
            jdbc.update("DELETE FROM sys_user WHERE id=?", id);
        }
    }

    private void recordChange(long id, String from, String to, LocalDateTime time) {
        jdbc.update("""
                INSERT INTO username_change_log(id,user_id,create_user,change_year,old_username,new_username,change_time)
                VALUES (?,?,?,?,?,?,?)
                """, IdWorker.getId(), id, id, time.getYear(), from, to, time);
    }

    @Test
    void 微信账号可在设密前修改且跨年只重置账号次数() throws Exception {
        var identity = new WechatMiniClient.Identity("rename_" + UUID.randomUUID(), null);
        when(client.exchangeLogin("rename-code")).thenReturn(identity);
        JsonNode pending = postJson("/auth/wechat/mini/login", Map.of("loginCode", "rename-code"), null);
        JsonNode login = postJson(
                "/auth/wechat/mini/register",
                Map.of(
                        "loginTicket",
                        pending.path("loginTicket").asString(),
                        "agreedPolicy",
                        true,
                        "policyVersion",
                        "2026-10-27"),
                null);
        String token = login.path("accessToken").asString();
        String bearer = "Bearer " + token;
        long id = login.path("id").asLong();
        int year = Year.now(ZoneId.of("Asia/Shanghai")).getValue();
        jdbc.update("UPDATE sys_user SET extra_data=jsonb_build_object('other', 'preserved') WHERE id=?", id);
        String path = "/auth/username";
        String old = login.path("accountUsername").asString();
        recordChange(id, "original_" + id, "previous_" + id, LocalDateTime.of(year - 1, 1, 1, 0, 0));
        recordChange(id, "previous_" + id, old, LocalDateTime.of(year - 1, 12, 31, 23, 59));
        String first = "first_" + id, second = "second_" + id;
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(put(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new ChangeUsernameReq(old, first))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", bearer))
                .andExpect(jsonPath("$.data.year").value(year))
                .andExpect(jsonPath("$.data.accountUsername").value(old))
                .andExpect(jsonPath("$.data.remainingChanges").value(2));
        mvc.perform(get("/user/info").header("Authorization", bearer))
                .andExpect(jsonPath("$.data.accountUsername").value(old));
        mvc.perform(put(path)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new ChangeUsernameReq(old, old.toUpperCase(Locale.ROOT)))))
                .andExpect(status().isBadRequest());
        mvc.perform(put(path)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new ChangeUsernameReq(old, "bad name"))))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
        mvc.perform(put(path)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new ChangeUsernameReq(old, first))))
                .andExpect(jsonPath("$.data.remainingChanges").value(1));
        mvc.perform(put(path)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new ChangeUsernameReq(old, second))))
                .andExpect(status().isConflict());
        mvc.perform(put(path)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new ChangeUsernameReq(first, second))))
                .andExpect(jsonPath("$.data.remainingChanges").value(0));
        mvc.perform(put(path)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new ChangeUsernameReq(second, old))))
                .andExpect(status().isConflict());
        mvc.perform(get("/user/info").header("Authorization", bearer))
                .andExpect(jsonPath("$.data.accountUsername").value(second))
                .andExpect(jsonPath("$.data.id").value(login.path("id").asString()))
                .andExpect(jsonPath("$.data.hasPassword").value(false))
                .andExpect(jsonPath("$.data.extraData").doesNotExist());
        assertTrue(jdbc.queryForObject(
                "SELECT extra_data=jsonb_build_object('other', 'preserved') FROM sys_user WHERE id=?",
                Boolean.class,
                id));
        assertEquals(
                4, jdbc.queryForObject("SELECT COUNT(*) FROM username_change_log WHERE user_id=?", Integer.class, id));
        assertEquals(
                List.of(List.of(old, first), List.of(first, second)),
                jdbc.query("""
                SELECT old_username, new_username FROM username_change_log
                WHERE user_id=? AND create_user=? AND change_year=? AND change_time IS NOT NULL
                ORDER BY change_time, id
                """, (rs, row) -> List.of(rs.getString(1), rs.getString(2)), id, id, year));
        postJson(
                "/auth/wechat/mini/password",
                Map.of("loginCode", "rename-code", "newPassword", "fixture-password"),
                token);
        JsonNode signedIn = postJson("/auth/login", Map.of("username", second, "password", "fixture-password"), null);
        assertEquals(login.path("id"), signedIn.path("id"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 账号占用不扣次数且并发修改只消耗一次() throws Exception {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        String old = "original_" + id, occupied = "taken_" + id;
        jdbc.update(
                "INSERT INTO sys_user(id,username,nickname) VALUES (?,?,?),(?,?,?)",
                id,
                old,
                "fixture",
                id - 1,
                occupied,
                "fixture");
        try (var pool = Executors.newFixedThreadPool(2)) {
            var failure = assertThrows(
                    ResponseStatusException.class,
                    () -> usernames.change(id, new ChangeUsernameReq(old, occupied.toUpperCase(Locale.ROOT))));
            assertEquals(409, failure.getStatusCode().value());
            assertEquals(2, usernames.status(id).remainingChanges());
            var start = new CountDownLatch(1);
            var a = pool.submit(() -> tryRename(start, id, old, "a_" + id));
            var b = pool.submit(() -> tryRename(start, id, old, "b_" + id));
            start.countDown();
            assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            assertEquals(1, usernames.status(id).remainingChanges());
            assertEquals("fixture", jdbc.queryForObject("SELECT nickname FROM sys_user WHERE id=?", String.class, id));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sys_user WHERE username=?", Integer.class, old));
            assertEquals(
                    List.of(usernames.status(id).accountUsername()),
                    jdbc.queryForList(
                            "SELECT new_username FROM username_change_log WHERE user_id=? AND old_username=?",
                            String.class,
                            id,
                            old));
        } finally {
            jdbc.update("DELETE FROM username_change_log WHERE user_id=?", id);
            jdbc.update("DELETE FROM sys_user WHERE id IN (?,?)", id, id - 1);
        }
    }

    private boolean tryRename(CountDownLatch start, long id, String old, String name) throws InterruptedException {
        start.await();
        try {
            usernames.change(id, new ChangeUsernameReq(old, name));
            return true;
        } catch (ResponseStatusException conflict) {
            assertEquals(409, conflict.getStatusCode().value());
            return false;
        }
    }

    @Autowired
    AuthAttemptStore attempts;

    private String mailCode(String email, String purpose) {
        var content = ArgumentCaptor.forClass(String.class);
        verify(mail).sendSimpleEmail(eq(email), anyString(), content.capture(), eq(purpose), anyString());
        return content.getValue().replaceAll("[^0-9]", "").substring(0, 6);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 原邮箱小程序和网页扫码可连续换绑且不影响账号次数() throws Exception {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        String name = "change_" + id, current = name + "@example.test", password = "fixture-password";
        String path = "/auth/email-binding";
        jdbc.update("""
                INSERT INTO sys_user(id,username,nickname,email,password,wechat_openid)
                VALUES (?,?,?,?,?,?)
                """, id, "before_" + id, name, current, PasswordUtil.hashPassword(password), name);
        try {
            usernames.change(id, new ChangeUsernameReq("before_" + id, "during_" + id));
            usernames.change(id, new ChangeUsernameReq("during_" + id, name));
            String token = postJson("/auth/login", Map.of("username", name, "password", password), null)
                    .path("accessToken")
                    .asString();
            String bearer = "Bearer " + token;
            when(client.exchangeLogin("owner-code")).thenReturn(new WechatMiniClient.Identity(name, null));
            when(client.exchangeLogin("wrong-code")).thenReturn(new WechatMiniClient.Identity("other", null));
            when(client.webLoginQrCode(any(), anyString())).thenReturn("data:image/png;base64,fixture");
            mvc.perform(post(path + "/verify")
                            .header("Authorization", bearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(Map.of("loginCode", "wrong-code"))))
                    .andExpect(status().isForbidden());
            mvc.perform(post(path + "/code")
                            .header("Authorization", bearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(
                                    Map.of("email", "other@example.test", "password", password))))
                    .andExpect(status().isConflict());
            verifyNoInteractions(mail);
            for (int step = 0; step < 3; step++) {
                String next = "new_" + step + "_" + id + "@example.test";
                Map<String, String> proof;
                if (step == 0) {
                    assertTrue(postJson(path + "/current-code", Map.of(), token).asInt() > 0);
                    String code = mailCode(current, "verify_email");
                    proof = Map.of("currentCode", code);
                } else if (step == 1) {
                    proof = Map.of("loginCode", "owner-code");
                } else {
                    JsonNode challenge = postJson("/auth/wechat/web/email-challenges", Map.of(), token);
                    String scene = challenge.path("scene").asString();
                    assertEquals(
                            "CHANGE_EMAIL",
                            postJson("/auth/wechat/web/scan", Map.of("scene", scene), token)
                                    .path("purpose")
                                    .asString());
                    postJson(
                            "/auth/wechat/web/confirm",
                            Map.of("scene", scene, "purpose", "CHANGE_EMAIL", "loginCode", "owner-code"),
                            token);
                    proof = Map.of(
                            "scene",
                            scene,
                            "browserSecret",
                            challenge.path("browserSecret").asString());
                }
                String ticket = postJson(path + "/verify", proof, token).asString();
                assertTrue(ticket.matches("[a-f0-9]{32}"));
                if (step == 0) {
                    mvc.perform(post(path + "/code")
                                    .header("Authorization", bearer)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(json.writeValueAsBytes(Map.of(
                                            "email", current.toUpperCase(Locale.ROOT), "verificationTicket", ticket))))
                            .andExpect(status().isBadRequest());
                }
                if (step > 0) {
                    clearInvocations(mail);
                }
                assertTrue(postJson(path + "/code", Map.of("email", next, "verificationTicket", ticket), token)
                                .asInt()
                        > 0);
                String code = mailCode(next, "change_email");
                mvc.perform(post(path)
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(Map.of(
                                        "email",
                                        next,
                                        "code",
                                        code.equals("000000") ? "000001" : "000000",
                                        "verificationTicket",
                                        ticket))))
                        .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
                mvc.perform(get("/user/info").header("Authorization", bearer))
                        .andExpect(jsonPath("$.data.email").value(current));
                postJson(path, Map.of("email", next, "code", code, "verificationTicket", ticket), token);
                verify(mail).sendSimpleEmail(eq(current), anyString(), anyString(), eq("email_changed"), isNull());
                mvc.perform(get("/user/info").header("Authorization", bearer))
                        .andExpect(jsonPath("$.data.email").value(next));
                String previous = current;
                assertThrows(ResponseStatusException.class, () -> attempts.requireEmailChange(id, previous, ticket));
                current = next;
            }
            assertEquals(0, usernames.status(id).remainingChanges());
            assertEquals(
                    2,
                    jdbc.queryForObject("SELECT COUNT(*) FROM username_change_log WHERE user_id=?", Integer.class, id));
        } finally {
            jdbc.update("DELETE FROM username_change_log WHERE user_id=?", id);
            jdbc.update("DELETE FROM login_log WHERE user_id=?", id);
            jdbc.update("DELETE FROM sys_user WHERE id=?", id);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"mini", "web", "password"})
    void 注册后通过本人验证和邮箱验证码首次绑定(String method) throws Exception {
        var identity = new WechatMiniClient.Identity("email_" + UUID.randomUUID(), null);
        when(client.exchangeLogin("register-code")).thenReturn(identity);
        when(client.exchangeLogin("verify-code")).thenReturn(identity);
        when(client.webLoginQrCode(any(), anyString())).thenReturn("data:image/png;base64,fixture");
        JsonNode pending = postJson("/auth/wechat/mini/login", Map.of("loginCode", "register-code"), null);
        JsonNode login = postJson(
                "/auth/wechat/mini/register",
                Map.of(
                        "loginTicket",
                        pending.path("loginTicket").asString(),
                        "agreedPolicy",
                        true,
                        "policyVersion",
                        "2026-10-27"),
                null);
        String token = login.path("accessToken").asString();
        String email = UUID.randomUUID() + "@example.test";
        String path = "/auth/email-binding";
        Map<String, String> body;
        if (method.equals("web")) {
            JsonNode challenge = postJson("/auth/wechat/web/email-challenges", Map.of(), token);
            String scene = challenge.path("scene").asString();
            JsonNode scan = postJson("/auth/wechat/web/scan", Map.of("scene", scene), token);
            assertEquals("EMAIL", scan.path("purpose").asString());
            postJson(
                    "/auth/wechat/web/confirm",
                    Map.of("scene", scene, "purpose", "EMAIL", "loginCode", "verify-code"),
                    token);
            body = Map.of(
                    "email",
                    email,
                    "scene",
                    scene,
                    "browserSecret",
                    challenge.path("browserSecret").asString());
        } else if (method.equals("mini")) {
            body = Map.of("email", email, "loginCode", "verify-code");
        } else {
            postJson(
                    "/auth/wechat/mini/password",
                    Map.of("loginCode", "verify-code", "newPassword", "fixture-password"),
                    token);
            body = Map.of("email", email, "password", "fixture-password");
        }
        mvc.perform(post(path + "/code")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("email", email))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(mail);
        assertTrue(postJson(path + "/code", body, token).asInt() > 0);
        var content = ArgumentCaptor.forClass(String.class);
        verify(mail).sendSimpleEmail(eq(email), anyString(), content.capture(), eq("bind_email"), anyString());
        String code = content.getValue().replaceAll("[^0-9]", "").substring(0, 6);
        String wrong = code.equals("000000") ? "000001" : "000000";
        mvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("email", email, "code", wrong))))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
        postJson(path, Map.of("email", email, "code", code), token);
        mvc.perform(get("/user/info").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.hasPassword").value(method.equals("password")));
        mvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("email", "other@example.test", "code", code))))
                .andExpect(status().isConflict());

        if (method.equals("mini")) {
            when(client.exchangeLogin("other-code"))
                    .thenReturn(new WechatMiniClient.Identity("other_" + UUID.randomUUID(), null));
            JsonNode other = postJson("/auth/wechat/mini/login", Map.of("loginCode", "other-code"), null);
            JsonNode registered = postJson(
                    "/auth/wechat/mini/register",
                    Map.of(
                            "loginTicket",
                            other.path("loginTicket").asString(),
                            "agreedPolicy",
                            true,
                            "policyVersion",
                            "2026-10-27"),
                    null);
            mvc.perform(post(path + "/code")
                            .header(
                                    "Authorization",
                                    "Bearer " + registered.path("accessToken").asString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(Map.of(
                                    "email", email.toUpperCase(java.util.Locale.ROOT), "loginCode", "other-code"))))
                    .andExpect(status().isConflict());
            verifyNoMoreInteractions(mail);
        }
    }

    @Test
    void 绑定邮箱与发送验证码都必须登录() throws Exception {
        for (String path : new String[] {
            "/auth/email-binding",
            "/auth/email-binding/code",
            "/auth/email-binding/verify",
            "/auth/email-binding/current-code"
        }) {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(mail);
    }

    @Test
    void 注册到业务访问及首次设密的完整接口契约() throws Exception {
        String openid = "http_" + UUID.randomUUID();
        when(client.enabled()).thenReturn(true);
        when(client.exchangeLogin("http-login-code")).thenReturn(new WechatMiniClient.Identity(openid, null));
        mvc.perform(get("/auth/wechat/mini/capabilities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
        JsonNode pending = postJson("/auth/wechat/mini/login", Map.of("loginCode", "http-login-code"), null);
        assertEquals("REGISTRATION_REQUIRED", pending.path("status").asString());
        assertTrue(pending.path("expiresIn").isInt(), "期限必须是数字，不能被全局 Long 序列化器转换成字符串");
        assertTrue(pending.path("accessToken").isNull());
        String ticket = pending.path("loginTicket").asString();
        mvc.perform(get("/user/info").header("Authorization", "Bearer " + ticket))
                .andExpect(status().isUnauthorized());
        JsonNode login = postJson(
                "/auth/wechat/mini/register",
                Map.of("loginTicket", ticket, "agreedPolicy", true, "policyVersion", "2026-10-27"),
                null);
        assertEquals("LOGGED_IN", login.path("status").asString());
        assertTrue(login.path("id").isString());
        assertFalse(login.path("hasPassword").asBoolean());
        String token = login.path("accessToken").asString();
        mvc.perform(get("/user/info").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.wechatBound").value(true))
                .andExpect(jsonPath("$.data.hasPassword").value(false))
                .andExpect(jsonPath("$.data.phone").doesNotExist())
                .andExpect(jsonPath("$.data.wechatOpenid").doesNotExist());
        postJson(
                "/auth/wechat/mini/password",
                Map.of("loginCode", "http-login-code", "newPassword", "fixture-new-password"),
                token);
        mvc.perform(get("/user/info").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.hasPassword").value(true));
        JsonNode repeated = postJson("/auth/wechat/mini/login", Map.of("loginCode", "http-login-code"), null);
        assertEquals(login.path("id"), repeated.path("id"));
        assertTrue(repeated.path("hasPassword").asBoolean());
        mvc.perform(post("/auth/wechat/mini/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(
                                Map.of("loginTicket", ticket, "agreedPolicy", true, "policyVersion", "2026-10-27"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 微信注册跳过设密后网页扫码设密并使用账号密码登录() throws Exception {
        var identity = new WechatMiniClient.Identity("web_" + UUID.randomUUID(), null);
        when(client.exchangeLogin("register-code")).thenReturn(identity);
        when(client.exchangeLogin("fresh-code")).thenReturn(identity);
        when(client.webLoginQrCode(any(), anyString())).thenReturn("data:image/png;base64,fixture");
        JsonNode pending = postJson("/auth/wechat/mini/login", Map.of("loginCode", "register-code"), null);
        JsonNode login = postJson(
                "/auth/wechat/mini/register",
                Map.of(
                        "loginTicket",
                        pending.path("loginTicket").asString(),
                        "agreedPolicy",
                        true,
                        "policyVersion",
                        "2026-10-27"),
                null);
        String token = login.path("accessToken").asString();
        JsonNode challenge = postJson("/auth/wechat/web/password-challenges", Map.of(), token);
        String scene = challenge.path("scene").asString();
        JsonNode scan = postJson("/auth/wechat/web/scan", Map.of("scene", scene), token);
        assertEquals("PASSWORD", scan.path("purpose").asString());
        assertEquals("SCANNED", scan.path("status").asString());
        postJson(
                "/auth/wechat/web/confirm",
                Map.of("scene", scene, "purpose", "PASSWORD", "loginCode", "fresh-code"),
                token);
        String password = "fixture-new-password";
        postJson(
                "/auth/wechat/web/password",
                Map.of(
                        "scene",
                        scene,
                        "browserSecret",
                        challenge.path("browserSecret").asString(),
                        "newPassword",
                        password),
                token);
        mvc.perform(get("/user/info").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.hasPassword").value(true));
        JsonNode signedIn = postJson(
                "/auth/login",
                Map.of("username", login.path("accountUsername").asString(), "password", password),
                null);
        assertEquals(login.path("id"), signedIn.path("id"));
    }

    @Test
    void 绑定和设密接口不能匿名访问() throws Exception {
        mvc.perform(post("/auth/wechat/mini/bind")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginTicket\":\"ticket\",\"password\":\"password\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/wechat/mini/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginCode\":\"code\",\"newPassword\":\"password\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(client);
    }

    @Test
    void 无手机号权限也可微信注册访问业务并再次登录同一账号() throws Exception {
        String openid = "no_phone_" + UUID.randomUUID();
        when(client.enabled()).thenReturn(true);
        when(client.exchangeLogin("register-code")).thenReturn(new WechatMiniClient.Identity(openid, null));
        mvc.perform(get("/auth/wechat/mini/capabilities"))
                .andExpect(jsonPath("$.data.registrationEnabled").value(true));
        JsonNode pending = postJson("/auth/wechat/mini/login", Map.of("loginCode", "register-code"), null);
        String ticket = pending.path("loginTicket").asString();
        JsonNode login = postJson(
                "/auth/wechat/mini/register",
                Map.of("loginTicket", ticket, "agreedPolicy", true, "policyVersion", "2026-10-27"),
                null);
        assertEquals("LOGGED_IN", login.path("status").asString());
        assertTrue(login.path("newUser").asBoolean());
        assertTrue(login.path("id").isString());
        mvc.perform(get("/user/info")
                        .header(
                                "Authorization",
                                "Bearer " + login.path("accessToken").asString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.wechatBound").value(true))
                .andExpect(jsonPath("$.data.phoneMasked").isEmpty());
        JsonNode repeated = postJson("/auth/wechat/mini/login", Map.of("loginCode", "register-code"), null);
        assertEquals(login.path("id"), repeated.path("id"));
        assertFalse(repeated.path("newUser").asBoolean());
        mvc.perform(post("/auth/wechat/mini/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(
                                Map.of("loginTicket", ticket, "agreedPolicy", true, "policyVersion", "2026-10-27"))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/auth/wechat/mini/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginTicket\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(100400));
    }

    private JsonNode postJson(String path, Object body, String token) throws Exception {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        JsonNode response = json.readTree(mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
        assertEquals(0, response.path("code").intValue(), response.toString());
        return response.path("data");
    }
}
