package top.aiolife.record.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.record.pojo.query.DailyStatusOptionQuery;
import top.aiolife.record.pojo.req.DailyStatusBatchReq;
import top.aiolife.record.pojo.req.DailyStatusCreateReq;
import top.aiolife.record.pojo.req.DailyStatusUpdateReq;
import top.aiolife.record.pojo.vo.DailyStatusOptionVO;
import top.aiolife.record.pojo.vo.DailyStatusRecordVO;
import top.aiolife.record.service.DailyStatusService;
import top.aiolife.sso.util.PasswordUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RecordApplicationTest
@Transactional
class DailyStatusRecordTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 31);
    private static final long USER = 9988661;

    @Autowired
    private DailyStatusService service;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    private DailyStatusRecordVO create(long user, LocalDate date, String text, String sticker) {
        var req = new DailyStatusCreateReq();
        req.setStatusDate(date);
        req.setStatusText(text);
        req.setStickerKey(sticker);
        return service.create(user, req);
    }

    private List<DailyStatusOptionVO> recent() {
        return service.options(USER, new DailyStatusOptionQuery()).getItems();
    }

    @Test
    void 单独换图和清空不影响其他天且删除仍可复用() {
        var first = create(USER, DAY, "　上班 ", "work");
        create(USER, DAY.plusDays(1), "上班", "work");
        create(USER, DAY.plusDays(2), "休息", null);
        var patch = new DailyStatusUpdateReq();
        patch.setStickerKey("remote");
        assertEquals("上班", service.update(USER, first.getId(), patch).getStatusText());
        var days = service.list(USER, DAY, DAY.plusDays(1));
        assertEquals("remote", days.getFirst().getStickerKey());
        assertEquals("work", days.getLast().getStickerKey());
        assertEquals(
                List.of("上班", "休息"),
                recent().stream().map(DailyStatusOptionVO::getStatusText).toList());
        assertEquals("remote", recent().getFirst().getStickerKey());
        var rename = new DailyStatusUpdateReq();
        rename.setStatusText("远程办公");
        assertEquals("remote", service.update(USER, first.getId(), rename).getStickerKey());
        patch.setStickerKey(null);
        assertNull(service.update(USER, first.getId(), patch).getStickerKey());
        service.delete(USER, first.getId());
        assertEquals(0, service.list(USER, DAY, DAY).size());
        assertEquals("远程办公", recent().getFirst().getStatusText());
        assertNull(recent().getFirst().getStickerKey());
        assertEquals(3, recent().size());
        assertNotEquals(first.getId(), create(USER, DAY, "休息", "rest").getId());
        var page = new DailyStatusOptionQuery();
        page.setPage(2);
        page.setPageSize(1);
        assertEquals(3L, service.options(USER, page).getTotal());
        assertEquals("远程办公", service.options(USER, page).getItems().getFirst().getStatusText());
    }

    @Test
    void 跨年批量只写空白日且重复提交不产生历史() {
        create(USER, DAY, "请假", "leave");
        var batch = new DailyStatusBatchReq();
        batch.setStartDate(DAY.minusDays(1));
        batch.setEndDate(DAY.plusDays(1));
        batch.setStatusText("出差");
        batch.setStickerKey("flight");
        var result = service.batch(USER, batch);
        assertEquals(2, result.getInsertedCount());
        assertEquals(1, result.getSkippedCount());
        assertEquals(
                List.of("flight", "leave", "flight"),
                result.getRecords().stream()
                        .map(DailyStatusRecordVO::getStickerKey)
                        .toList());
        batch.setStatusText("未保存");
        assertEquals(0, service.batch(USER, batch).getInsertedCount());
        assertEquals(2, recent().size());
        assertEquals("出差", recent().getFirst().getStatusText());
        assertThrows(ResponseStatusException.class, () -> create(USER, DAY, "重复", null));
    }

    @Test
    void 个人数据按账号隔离且无效输入不入库() {
        var other = create(USER + 1, DAY, "休息", "rest");
        var patch = new DailyStatusUpdateReq();
        patch.setStatusText("出差");
        assertThrows(ResponseStatusException.class, () -> service.update(USER, other.getId(), patch));
        assertThrows(ResponseStatusException.class, () -> service.delete(USER, other.getId()));
        assertThrows(ResponseStatusException.class, () -> create(USER, DAY, "　 ", null));
        assertThrows(ResponseStatusException.class, () -> create(USER, DAY, "休息", "not-a-sticker"));
        assertThrows(ResponseStatusException.class, () -> service.list(USER, DAY, DAY.plusDays(366)));
        assertThrows(ResponseStatusException.class, () -> service.list(USER, DAY, DAY.minusDays(1)));
        assertEquals(0, recent().size());
        assertEquals(0, service.list(USER, DAY, DAY).size());
        create(USER, DAY, "出差", null);
        assertEquals("休息", service.list(USER + 1, DAY, DAY).getFirst().getStatusText());
    }

    private JsonNode response(MockHttpServletRequestBuilder request, int expectedCode) throws Exception {
        var result = json.readTree(mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
        assertTrue(result.path("code").isInt());
        assertEquals(expectedCode, result.path("code").asInt());
        return result.path("data");
    }

    @Test
    void 登录后按本地日期读写且菜单锁同时保护历史与批量() throws Exception {
        long user = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        String username = "day" + user;
        String password = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO sys_user(id,username,nickname,password,role) VALUES (?,?,?,?,?)",
                user,
                username,
                "测试用户",
                PasswordUtil.hashPassword(password),
                "user");
        var login = response(
                post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("username", username, "password", password))),
                0);
        String auth = "Bearer " + login.path("accessToken").asString();
        String path = "/daily-status-records";
        String body = """
                {"statusDate":"2028-02-29","statusText":"上班","stickerKey":"work"}
                """;
        var record = response(
                post(path)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body),
                0);
        assertTrue(record.path("id").isString());
        String item = path + "/" + record.path("id").asString();
        var saved = response(
                put(item)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stickerKey\":null}"),
                0);
        assertEquals("上班", saved.path("statusText").asString());
        assertTrue(saved.path("stickerKey").isNull());
        var list = response(
                get(path)
                        .header("Authorization", auth)
                        .param("startDate", "2028-01-01")
                        .param("endDate", "2028-12-31"),
                0);
        assertEquals("2028-02-29", list.path(0).path("statusDate").asString());
        var page = response(
                get(path + "/options")
                        .header("Authorization", auth)
                        .param("page", "1")
                        .param("pageSize", "30"),
                0);
        assertTrue(page.path("total").isInt());
        assertEquals("上班", page.path("items").path(0).path("statusText").asString());
        response(
                post(path)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("2028", "2027")),
                ResponseCodeConst.PARAM_FAIL);
        response(
                put(item)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statusText\":null}"),
                ResponseCodeConst.PARAM_FAIL);
        String batch = """
                {"startDate":"2028-02-28","endDate":"2028-03-01","statusText":"出差","stickerKey":"flight"}
                """;
        var filled = response(
                post(path + "/batch")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch),
                0);
        assertEquals(2, filled.path("insertedCount").asInt());
        assertEquals(1, filled.path("skippedCount").asInt());
        assertEquals("上班", filled.path("records").path(1).path("statusText").asString());

        jdbc.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(?,?,1500)", user, user);
        int blocked = ResponseCodeConst.SECONDARY_LOCK_REQUIRED;
        response(
                get(path)
                        .header("Authorization", auth)
                        .param("startDate", "2028-02-01")
                        .param("endDate", "2028-02-29"),
                blocked);
        response(get(path + "/options").header("Authorization", auth), blocked);
        response(
                post(path + "/batch")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch),
                blocked);
        response(delete(item).header("Authorization", auth), blocked);
    }
}
