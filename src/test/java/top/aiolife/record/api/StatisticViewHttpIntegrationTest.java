package top.aiolife.record.api;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.sso.util.PasswordUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用测试用户走实际登录、角色判断、路由二级锁和结构化 JSON 请求。 */
@RecordApplicationTest
@Transactional
class StatisticViewHttpIntegrationTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    private String login(long user, String role) throws Exception {
        String name = "stat" + user;
        String password = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO sys_user(id, username, nickname, password, role) VALUES (?,?,?,?,?)",
                user,
                name,
                name,
                PasswordUtil.hashPassword(password),
                role);
        var request = post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("username", name, "password", password)));
        JsonNode result = json.readTree(mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
        assertEquals(0, result.path("code").asInt(-1));
        String token = result.path("data").path("accessToken").asString("");
        assertTrue(!token.isEmpty());
        return "Bearer " + token;
    }

    private JsonNode getData(String path, String auth) throws Exception {
        return json.readTree(mvc.perform(get(path).header("Authorization", auth))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    }

    @Test
    void 管理接口仅允许管理员且受菜单锁保护_普通用户可按结构化规则创建独立目标() throws Exception {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        String user = login(id, "user");
        String admin = login(id - 1, "admin");
        mvc.perform(get("/statistics/admin/sources").header("Authorization", user))
                .andExpect(status().isForbidden());
        assertEquals(0, getData("/statistics/admin/sources", admin).path("code").asInt(-1));
        jdbc.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(?,?,2308)", id, id - 1);
        assertEquals(
                2001, getData("/statistics/admin/views", admin).path("code").asInt(-1));
        var data = getData("/statistics/views", user);
        assertEquals(0, data.path("code").asInt(-1));
        assertTrue(data.path("data").size() >= 7);
        String body = """
                {"title":"每周阅读","type":2,"status":"in_progress","progressMode":"view","targetValue":3,
                 "startDate":"2026-06-01 00:00:00","cycleRule":{"interval":1,"scope":"weekdays","dates":[1,2,3,4,5],
                 "mode":"days","excluded":["2026-06-04"],"required":1,"conditions":[{"value":30,
                 "measure":{"view":"time_activity","field":"duration","function":"sum","filters":[]}}]}}
                """;
        var response = json.readTree(mvc.perform(post("/goals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("Authorization", user))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
        assertEquals(0, response.path("code").asInt(-1));
        var goal = response.path("data");
        assertTrue(goal.path("id").isString());
        assertEquals(
                "2026-06-04", goal.path("cycleRule").path("excluded").path(0).asString());
        assertTrue(goal.path("currentValue").isNumber());
        assertTrue(goal.path("eligibleDays").isNumber());
        assertTrue(!goal.has("cycleLog"));
    }
}
