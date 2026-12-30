package top.aiolife.record.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用实际菜单、二级锁、统计来源、持久化和 MVC 序列化，测试账号无外部绑定。 */
class AchievementControllerIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void wear_同账号读取佩戴选择且过期摘下请求不能撤销其他设备的新选择() throws Exception {
        jdbc.update("INSERT INTO sys_user(id, username, nickname) VALUES (?, 'wear-fixture', '佩戴测试')", TEST_USER_ID);
        jdbc.update("""
                INSERT INTO user_achievement(id,user_id,badge_code,progress,checked_at,unlocked_at,create_user,update_user)
                VALUES (812343,?,'01',1,now(),now(),?,?), (812344,?,'02',10,now(),now(),?,?)
                """, TEST_USER_ID, TEST_USER_ID, TEST_USER_ID, TEST_USER_ID, TEST_USER_ID, TEST_USER_ID);
        mvc.perform(get("/achievements")).andExpect(jsonPath("$.data.wornCode").isEmpty());
        for (String code : new String[] {"01", "01", "02"}) {
            mvc.perform(put("/achievements/{id}/wear", code)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"worn\":true}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.wornCode").value(code));
            mvc.perform(get("/achievements"))
                    .andExpect(jsonPath("$.data.wornCode").value(code));
        }
        mvc.perform(put("/achievements/01/wear")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"worn\":false}"))
                .andExpect(jsonPath("$.data.wornCode").value("02"));
        mvc.perform(post("/achievements/refresh"))
                .andExpect(jsonPath("$.data.wornCode").value("02"));
        mvc.perform(put("/achievements/02/wear")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"worn\":false}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.wornCode").isEmpty());
        mvc.perform(get("/achievements")).andExpect(jsonPath("$.data.wornCode").isEmpty());
    }

    @Test
    void refresh_普通账号按历史日期解锁并在记录删除后保留已读徽章() throws Exception {
        jdbc.update("INSERT INTO sys_user(id, username, nickname) VALUES (?, 'album-fixture', '图鉴测试')", TEST_USER_ID);
        jdbc.update(
                "INSERT INTO thought(id, user_id, content, create_time) VALUES (812340, ?, '图鉴', DATE '2024-03-04')",
                TEST_USER_ID);
        jdbc.update(
                "INSERT INTO wardrobe_item(id, user_id, name, create_time) VALUES (812341, ?, '衬衫', DATE '2024-03-05')",
                TEST_USER_ID);
        jdbc.update(
                "INSERT INTO device(id, user_id, name, create_time) VALUES (812342, ?, '耳机', DATE '2024-03-06')",
                TEST_USER_ID);
        String badge = "$.data.items[?(@.code == '36')]";
        mvc.perform(post("/achievements/refresh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items", hasSize(168)))
                .andExpect(jsonPath("$.data.items[?(@.category == '设备')]", hasSize(8)))
                .andExpect(jsonPath("$.data.items[?(@.code == '160')].unlockedOn", contains("2024-03-06")))
                .andExpect(jsonPath("$.data.items[?(@.category == '衣橱')]", hasSize(8)))
                .andExpect(jsonPath("$.data.items[?(@.code == '151')].unlockedOn", contains("2024-03-05")))
                .andExpect(jsonPath("$.data.failedSources").isEmpty())
                .andExpect(jsonPath(badge + ".unlockedOn", contains("2024-03-04")))
                .andExpect(jsonPath(badge + ".unread", contains(true)))
                .andExpect(jsonPath("$.data.items[?(@.name == '隐藏成就')]", hasSize(6)));
        mvc.perform(post("/achievements/seen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codes\":[\"36\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        jdbc.update("UPDATE thought SET is_deleted=1 WHERE id=812340 AND user_id=?", TEST_USER_ID);
        mvc.perform(post("/achievements/refresh"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.failedSources").isEmpty());
        mvc.perform(get("/achievements"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath(badge + ".unlocked", contains(true)))
                .andExpect(jsonPath(badge + ".unlockedOn", contains("2024-03-04")))
                .andExpect(jsonPath(badge + ".unread", contains(false)));
    }
}
