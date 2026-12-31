package top.aiolife.sso.api;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.record.api.RecordApplicationTest;
import top.aiolife.sso.util.PasswordUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 验证两端共用的真实消息路由、认证、菜单锁和 JSON 字段。 */
@RecordApplicationTest
@Transactional
class MessageConversationHttpIntegrationTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    private JsonNode response(MockHttpServletRequestBuilder request) throws Exception {
        return json.readTree(mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    }

    private JsonNode data(MockHttpServletRequestBuilder request) throws Exception {
        var result = response(request);
        assertTrue(result.path("code").isInt());
        assertEquals(0, result.path("code").asInt());
        return result.path("data");
    }

    @Test
    void 消息会话要求登录_分类目录上锁后仍可检索会话并按已展示的最大消息标记已读() throws Exception {
        String list = "/message/conversations";
        mvc.perform(get(list)).andExpect(status().isUnauthorized());
        mvc.perform(get(list + "/system/messages")).andExpect(status().isUnauthorized());
        mvc.perform(put(list + "/system/read")).andExpect(status().isUnauthorized());

        long user = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        long peer = user - 1;
        String name = "msg" + user;
        String password = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO sys_user(id, username, nickname, password, role) VALUES (?,?,?,?,?)",
                user,
                name,
                "测试用户",
                PasswordUtil.hashPassword(password),
                "user");
        jdbc.update("INSERT INTO sys_user(id, username, nickname) VALUES (?,?,?)", peer, "peer" + peer, "林%晓");
        String token = data(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("username", name, "password", password))))
                .path("accessToken")
                .asString("");
        assertFalse(token.isBlank());
        String auth = "Bearer " + token;
        jdbc.update("""
                INSERT INTO message(id,sender_id,receiver_id,type,title,content,is_read) VALUES
                (9007199254740993,?,?,1,'Chat Message','第一条',0),
                (9007199254740994,?,?,1,'Chat Message','第二条',0),
                (9007199254740995,NULL,?,0,'提示','系统通知',1)
                """, peer, user, peer, user, user);
        String thread = list + "/" + peer;
        var conversations = data(get(list)
                .header("Authorization", auth)
                .param("page", "1")
                .param("pageSize", "1")
                .param("unreadOnly", "true")
                .param("keyword", "林%"));
        assertTrue(conversations.path("total").isNull());
        var summary = conversations.path("items").path(0);
        assertEquals(String.valueOf(peer), summary.path("userId").asString());
        assertTrue(summary.path("lastMessageId").isString());
        assertEquals("9007199254740994", summary.path("lastMessageId").asString());
        assertEquals("第二条", summary.path("lastMessage").asString());
        assertTrue(summary.path("unreadCount").isInt());
        assertEquals(2, summary.path("unreadCount").asInt());
        assertFalse(summary.has("avatarHash"));
        var history = data(get(thread + "/messages")
                .header("Authorization", auth)
                .param("beforeId", "9007199254740994")
                .param("pageSize", "30"));
        assertEquals(1, history.size());
        assertTrue(history.path(0).path("id").isString());
        assertTrue(history.path(0).path("isRead").isBoolean());
        var newer = data(get(thread + "/messages")
                .header("Authorization", auth)
                .param("afterId", "9007199254740993")
                .param("pageSize", "30"));
        assertEquals(1, newer.size());
        assertEquals("9007199254740994", newer.path(0).path("id").asString());
        data(put(thread + "/read").header("Authorization", auth).param("throughId", "9007199254740993"));
        assertEquals(
                1,
                data(get("/message/unread-count").header("Authorization", auth))
                        .path("count")
                        .asInt());
        jdbc.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(?,?,2201)", user, user);
        var locked = response(get("/timeTrackerCategory/list").header("Authorization", auth));
        assertEquals(2001, locked.path("code").asInt());
        var lockData = locked.path("data");
        assertEquals("/profile/category-management", lockData.path("menuPath").asString());
        var unread = data(get(list).header("Authorization", auth).param("unreadOnly", "true"));
        assertEquals(1, unread.path("items").size());
        var unreadPeer = unread.path("items").path(0);
        assertEquals(String.valueOf(peer), unreadPeer.path("userId").asString());
        var messages = data(get(thread + "/messages").header("Authorization", auth));
        assertEquals(2, messages.size());
        data(put(thread + "/read").header("Authorization", auth).param("throughId", "9007199254740994"));
        assertEquals(
                0,
                data(get("/message/unread-count").header("Authorization", auth))
                        .path("count")
                        .asInt());
    }
}
