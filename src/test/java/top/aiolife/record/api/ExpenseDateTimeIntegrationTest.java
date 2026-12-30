package top.aiolife.record.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** 通过同一套 MVC 和 PostgreSQL 核对手记、账单导入、局部编辑与日历合计。 */
class ExpenseDateTimeIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @Test
    void 同一天手记不填时刻和导入带秒时刻均可查询统计() throws Exception {
        jdbc.update(
                "INSERT INTO sys_user(id, username, nickname) VALUES (?, 'expense-date-fixture', '支出测试')",
                TEST_USER_ID);
        mvc.perform(post("/expense").contentType(MediaType.APPLICATION_JSON).content("""
                {"expenseDate":"2036-02-29","expenseTypeId":"81","payTypeId":"1","bookkeepingAmount":15.5}
                """))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(post("/expense/saveBatch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                [{"expenseDate":"2036-02-29","expenseTime":"23:59:57","expenseTypeId":"81","payTypeId":"1","bookkeepingAmount":10}]
                """))
                .andExpect(jsonPath("$.code").value(0));
        var page = mvc.perform(get("/expense/query")
                        .param("startTime", "2036-02-29 00:00:00")
                        .param("endTimeBefore", "2036-03-01 00:00:00"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.totalAmount").value("25.50"))
                .andExpect(jsonPath("$.data.items[0].expenseTime").value("23:59:57"))
                .andExpect(jsonPath("$.data.items[1].expenseDate").value("2036-02-29"))
                .andExpect(jsonPath("$.data.items[1].expenseTime").doesNotHaveJsonPath())
                .andReturn()
                .getResponse();
        String id = json.readTree(page.getContentAsByteArray())
                .at("/data/items/0/id")
                .asString();
        mvc.perform(put("/expense")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"" + id + "\",\"expenseTime\":null}"))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(get("/expense/query").param("year", "2036"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[*].expenseTime").isEmpty());
        mvc.perform(get("/home/sections/expense/calendar").param("date", "2036-02"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.buckets[28].amount").value(25.5));
        mvc.perform(get("/expense/statisticsByMonth"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath(
                        "$.data[?(@.year == 2036 && @.month == 2)].detail[0].bookkeepingAmount", contains(25.5)));
        mvc.perform(get("/expense/statisticsByYear"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.year == 2036)].detail[0].bookkeepingAmount", contains(25.5)));
    }
}
