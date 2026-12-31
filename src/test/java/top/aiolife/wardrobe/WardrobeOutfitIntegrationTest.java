package top.aiolife.wardrobe;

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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.record.api.RecordApplicationTest;
import top.aiolife.sso.mapper.AccountErasureMapper;
import top.aiolife.sso.util.PasswordUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

@RecordApplicationTest
@Transactional
class WardrobeOutfitIntegrationTest {
    private static final String PATH = "/wardrobe/outfits";
    private static final String FIRST = "901234567890123456";
    private static final String SECOND = "901234567890123457";
    private static final String OTHER = "901234567890123458";
    private static final String LAYOUT = """
            {"x":50,"y":50,"w":24,"h":24,"r":-15,"z":2,"manual":true,"frame":{"x":0.1,"y":0,"zoom":1.5}}
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AccountErasureMapper erasure;

    private final long user = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    private String auth;

    private void setup() throws Exception {
        String username = "outfit" + user;
        String password = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO sys_user(id, username, nickname, password, role) VALUES (?,?,?,?,?)",
                user,
                username,
                username,
                PasswordUtil.hashPassword(password),
                "user");
        auth = "Bearer "
                + ok(post("/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(Map.of("username", username, "password", password))))
                        .path("accessToken")
                        .asString();
        jdbc.update("""
                INSERT INTO wardrobe_item(id,user_id,name,category_id)
                VALUES(901234567890123456,?,'金戒指',261219040000001206),
                      (901234567890123457,?,'银戒指',261219040000001206),
                      (901234567890123458,?,'他人戒指',261219040000001206)
                """, user, user, user - 1);
    }

    private String part(String id) {
        return """
                {"itemId":"%s","flatLayout":%s,"wearLayout":%s}
                """.formatted(id, LAYOUT, LAYOUT.replace("\"x\":50", "\"x\":70"));
    }

    private JsonNode call(MockHttpServletRequestBuilder request) throws Exception {
        if (auth != null) {
            request.header("Authorization", auth);
        }
        return json.readTree(mvc.perform(request).andReturn().getResponse().getContentAsByteArray());
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        var response = call(request);
        assertEquals(
                0,
                response.path("code").asInt(-1),
                () -> response.path("message").asString(""));
        return response.path("data");
    }

    private JsonNode create(String... scene) throws Exception {
        return ok(post(PATH).contentType(MediaType.APPLICATION_JSON).content("""
                {"scene":%s,"season":["春","秋"],"rating":4,"remark":"双戒","items":[%s,%s]}
                """.formatted(
                        json.writeValueAsString(scene), part(FIRST), part(SECOND))));
    }

    private MockHttpServletRequestBuilder move(String id, String target, boolean after) {
        return put(PATH + "/order").contentType(MediaType.APPLICATION_JSON).content("""
                {"id":"%s","targetId":"%s","after":%s}
                """.formatted(id, target, after));
    }

    private static List<String> ids(JsonNode page) {
        return page.path("items")
                .valueStream()
                .map(row -> row.path("id").asString())
                .toList();
    }

    @Test
    void 调整搭配顺序跨筛选和分页生效_保留内容版本和最近场景_喜爱度排序独立() throws Exception {
        setup();
        String first = create("通勤", "晨跑").path("id").asString();
        String hidden = create("旅行").path("id").asString();
        String last = create("通勤").path("id").asString();
        jdbc.update("UPDATE wardrobe_outfit SET update_time='2026-01-03' WHERE id=?", Long.parseLong(first));
        jdbc.update("UPDATE wardrobe_outfit SET update_time='2026-01-02',rating=0 WHERE id=?", Long.parseLong(hidden));
        jdbc.update("UPDATE wardrobe_outfit SET update_time='2026-01-01' WHERE id=?", Long.parseLong(last));
        var before = ok(get(PATH));
        assertEquals(List.of(first, hidden, last), ids(before));
        var detail = before.path("items").get(2);
        assertFalse(detail.get("hasCustomOrder").asBoolean());
        var expected = json.valueToTree(List.of(last, first, hidden));
        assertEquals(expected, ok(move(last, first, false)));
        assertEquals(expected, ok(move(last, first, false)));
        var after = ok(get(PATH));
        assertEquals(List.of(last, first, hidden), ids(after));
        assertEquals(before.path("scenes"), after.path("scenes"));
        var moved = ok(get(PATH + "/" + last));
        assertTrue(moved.get("hasCustomOrder").asBoolean());
        assertEquals(detail.path("items"), moved.path("items"));
        assertEquals(detail.path("updateTime"), moved.path("updateTime"));
        assertEquals(1, moved.path("version").asInt());
        assertEquals(List.of(last, first), ids(ok(get(PATH).param("scene", "通勤"))));
        assertEquals(List.of(first), ids(ok(get(PATH).param("pageSize", "1").param("page", "2"))));
        for (String sort : List.of("RATING_ASC", "RATING_DESC")) {
            assertEquals(List.of(first, last, hidden), ids(ok(get(PATH).param("sort", sort))));
        }
        var edited = ok(put(PATH + "/" + first)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":1,\"name\":\"新名称\"}"));
        assertTrue(edited.get("hasCustomOrder").asBoolean());
        assertEquals(List.of(last, first, hidden), ids(ok(get(PATH))));
        String added = create("散步").path("id").asString();
        assertEquals(List.of(added, last, first, hidden), ids(ok(get(PATH))));
        assertEquals(json.valueToTree(List.of(last, first, added, hidden)), ok(move(added, first, true)));
    }

    @Test
    void 搭配排序拒绝他人已删自身及非法分组_不改动顺序() throws Exception {
        setup();
        String id = create("聚会").path("id").asString();
        String target = create("运动").path("id").asString();
        String removed = create("通勤").path("id").asString();
        ok(delete(PATH + "/" + removed).param("version", "1"));
        jdbc.update("INSERT INTO wardrobe_outfit(id,user_id) VALUES(?,?)", Long.parseLong(OTHER), user - 1);
        for (var invalid : List.of(
                move(id, id, false),
                move(OTHER, target, false),
                move(id, OTHER, true),
                move(removed, target, true),
                move(id, removed, false))) {
            assertNotEquals(0, call(invalid).path("code").asInt());
        }
        for (String invalid : List.of(
                "{\"id\":\"%s\",\"after\":false}",
                "{\"id\":\"%s\",\"targetId\":\"%s\"}",
                "{\"id\":\"%s\",\"targetId\":\"%s\",\"after\":false,\"isPinned\":0}")) {
            var response = call(put(PATH + "/order")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(invalid.formatted(id, target)));
            assertNotEquals(0, response.path("code").asInt());
        }
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT count(*) FROM wardrobe_outfit WHERE (user_id=? OR id=?) AND sort_order<>0",
                        Integer.class,
                        user,
                        Long.parseLong(OTHER)));
        assertEquals(json.valueToTree(List.of(id, target)), ok(move(id, target, false)));
    }

    @Test
    void 同类多件与两套布局_动态场景反查_更新与删除() throws Exception {
        setup();
        var saved = create("  年会  ");
        assertEquals("年会", saved.path("scene").path(0).asString());
        assertTrue(saved.path("name").isNull());
        assertTrue(saved.path("id").isString());
        assertEquals(1, saved.path("version").asInt());
        var first = saved.path("items").path(0);
        assertEquals(FIRST, first.path("item").path("id").asString());
        assertEquals(50, first.path("flatLayout").path("x").asDouble());
        assertEquals(70, first.path("wearLayout").path("x").asDouble());
        assertTrue(first.path("wearLayout").path("manual").asBoolean());
        create("休闲");
        var page = ok(get(PATH)
                .param("itemId", SECOND)
                .param("season", "冬", "秋")
                .param("keyword", "银戒")
                .param("scene", "年会")
                .param("sort", "RATING_DESC")
                .param("pageSize", "1"));
        assertEquals(1, page.path("total").asInt());
        assertEquals(2, page.path("scenes").size());
        assertEquals(1, page.path("items").size());
        String path = PATH + "/" + saved.path("id").asString();
        var changed = ok(put(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":1,\"scene\":null,\"rating\":0,\"season\":[],\"displayMode\":\"FLAT\"}"));
        assertEquals(2, changed.path("items").size());
        assertEquals("双戒", changed.path("remark").asString());
        assertEquals("FLAT", changed.path("displayMode").asString());
        assertEquals(0, changed.path("rating").asInt());
        assertTrue(changed.path("scene").isNull() && changed.path("season").isNull());
        assertEquals(1, ok(get(PATH)).path("scenes").size());
        var one = ok(put(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":2,\"items\":[" + part(SECOND) + "]}"));
        assertEquals(1, one.path("items").size());
        assertEquals(1, ok(get(PATH).param("itemId", FIRST)).path("total").asInt());
        assertEquals(3, ok(get(path)).path("version").asInt());
        ok(delete(path).param("version", "3"));
        assertEquals(1, ok(get(PATH)).path("total").asInt());
        assertEquals(
                3,
                jdbc.queryForObject(
                        "SELECT count(*) FROM wardrobe_item WHERE id IN (901234567890123456,901234567890123457,901234567890123458) AND is_deleted=0",
                        Integer.class));
    }

    @Test
    void 多场景按顺序去重_筛选任一不重计_逐项搜索和局部更新() throws Exception {
        setup();
        var saved = create(" 通勤 ", "约会", "通勤");
        var labels = json.readTree("[\"通勤\",\"约会\"]");
        assertEquals(labels, saved.path("scene"));
        create("旅行", "约会");
        create("通勤日");
        var page = ok(get(PATH).param("scene", "通勤", "约会").param("pageSize", "1"));
        assertEquals(2, page.path("total").asInt());
        assertEquals(4, page.path("scenes").size());
        assertEquals(2, page.path("items").path(0).path("scene").size());
        var second =
                ok(get(PATH).param("scene", "通勤", "约会").param("pageSize", "1").param("page", "2"));
        assertTrue(second.path("scenes").isNull());
        assertNotEquals(
                page.path("items").get(0).get("id"), second.path("items").get(0).get("id"));
        assertEquals(1, ok(get(PATH).param("scene", "通勤")).path("total").asInt());
        assertEquals(2, ok(get(PATH).param("keyword", "勤")).path("total").asInt());
        assertEquals(0, ok(get(PATH).param("keyword", "\", \"")).path("total").asInt());
        String path = PATH + "/" + saved.get("id").asString();
        assertEquals(
                labels,
                ok(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"version\":1,\"rating\":0}"))
                        .path("scene"));
        var changed = ok(put(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":2,\"scene\":[\" 旅行\",\"夜跑\",\"旅行\"]}"));
        assertEquals(json.readTree("[\"旅行\",\"夜跑\"]"), changed.path("scene"));
        ok(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"version\":3,\"scene\":[]}"));
        assertTrue(ok(get(path)).path("scene").isNull());
    }

    @Test
    void 搭配名称可补填_省略保留_显式清空() throws Exception {
        setup();
        var saved = create("通勤");
        String path = PATH + "/" + saved.path("id").asString();
        int version = 1;
        for (String clear : List.of("null", "\"\"", "\"   \"")) {
            var named = ok(put(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"version\":" + version++ + ",\"name\":\" 雨天 \"}"));
            assertEquals("雨天", named.path("name").asString());
            var rated = ok(put(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"version\":" + version++ + ",\"rating\":2}"));
            assertEquals("雨天", rated.path("name").asString());
            var cleared = ok(put(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"version\":" + version++ + ",\"name\":" + clear + "}"));
            assertTrue(cleared.path("name").isNull());
            assertTrue(ok(get(PATH)).path("items").path(0).path("name").isNull());
            assertEquals(2, cleared.path("items").size());
        }
    }

    @Test
    void 拒绝越权重复及非法布局_不能删除被引用衣物() throws Exception {
        setup();
        for (String value : List.of(
                "",
                part(OTHER),
                part(FIRST) + "," + part(FIRST),
                part(FIRST).replace("\"w\":24", "\"w\":100"),
                part(FIRST).replace("1.5", "5.6"))) {
            var response =
                    call(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"items\":[" + value + "]}"));
            assertNotEquals(0, response.path("code").asInt());
        }
        assertEquals(0, ok(get(PATH)).path("total").asInt());
        String fileId = UUID.randomUUID().toString();
        String hash = fileId.replace("-", "").repeat(2);
        jdbc.update("""
                INSERT INTO storage_object(id,bucket,object_key,content_hash,file_size,content_type)
                VALUES (?,'fixture',?,?,68,'image/png')
                """, user, "objects/" + hash.substring(0, 2) + "/" + hash + ".png", hash);
        jdbc.update("""
                INSERT INTO attachment(id,file_key,create_user,user_id,biz_type,biz_id,storage_object_id)
                VALUES (?,?,?,?,?,?,?)
                """, user, fileId, user, user, "wardrobe_item_cover", Long.parseLong(FIRST), user);
        var saved = create("通勤");
        String path = PATH + "/" + saved.path("id").asString();
        assertEquals(
                "这件衣物仍在搭配中，请先替换或移除",
                call(delete("/wardrobe/items/" + FIRST)).path("message").asString());
        assertNotEquals(0, call(delete(path).param("version", "9")).path("code").asInt());
        assertEquals(
                "搭配已更新或不存在，请重新打开",
                call(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"version\":9,\"name\":\"旧值\"}"))
                        .path("message")
                        .asString());
        assertEquals(1, ok(get(path)).path("version").asInt());
        assertEquals(
                fileId,
                ok(get(path)).path("items").get(0).path("item").path("fileId").asString());
        ok(put("/wardrobe/items/" + FIRST)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fileId\":null}"));
        var updated = ok(get(path));
        assertEquals(2, updated.path("version").asInt());
        assertTrue(updated.path("items").path(0).path("item").path("fileId").isNull());
        assertTrue(
                updated.path("items").path(0).path("wearLayout").path("frame").isNull());
        assertEquals(
                70, updated.path("items").path(0).path("wearLayout").path("x").asInt());
        assertTrue(
                updated.path("items").path(0).path("flatLayout").path("frame").isNull());
        assertTrue(
                updated.path("items").path(1).path("flatLayout").path("frame").isObject());
        ok(delete(path).param("version", "2"));
        ok(delete("/wardrobe/items/" + FIRST));
    }

    @Test
    void 仅本人可读写且保留词和空选品均不写入() throws Exception {
        setup();
        jdbc.update(
                "INSERT INTO wardrobe_outfit(id,user_id,name,scene) VALUES(?,?,?,?)",
                Long.parseLong(OTHER),
                user - 1,
                "他人搭配",
                "[\"私人场景\"]");
        String hidden = PATH + "/" + OTHER;
        assertNotEquals(0, call(get(hidden)).path("code").asInt());
        assertNotEquals(
                0,
                call(put(hidden).contentType(MediaType.APPLICATION_JSON).content("{\"version\":1,\"name\":\"改名\"}"))
                        .path("code")
                        .asInt());
        assertNotEquals(
                0, call(delete(hidden).param("version", "1")).path("code").asInt());
        assertEquals(0, ok(get(PATH)).path("scenes").size());
        var original = create(" 露营 ");
        assertEquals("露营", original.path("scene").path(0).asString());
        String path = PATH + "/" + original.path("id").asString();
        for (String field : List.of(
                "\"scene\":\"通勤\"",
                "\"scene\":[\"其他\"]",
                "\"scene\":[\"全部\"]",
                "\"scene\":[\"通勤\",\"  \"]",
                "\"scene\":[null]",
                "\"scene\":[\"" + "衣".repeat(51) + "\"]",
                "\"items\":[]",
                "\"items\":null",
                "\"name\":\"" + "衣".repeat(101) + "\"",
                "\"displayMode\":\"WRONG\"",
                "\"rating\":6")) {
            assertNotEquals(
                    0,
                    call(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"version\":1," + field + "}"))
                            .path("code")
                            .asInt(),
                    field);
        }
        var after = ok(get(path));
        assertEquals(1, after.path("version").asInt());
        assertEquals(2, after.path("items").size());
    }

    @Test
    void 注销同时清理有效和已删除搭配并保留他人记录() throws Exception {
        setup();
        var first = create("通勤");
        ok(delete(PATH + "/" + first.get("id").asString()).param("version", "1"));
        create("旅行");
        jdbc.update(
                "INSERT INTO wardrobe_outfit(id,user_id,name) VALUES(?,?,?)", Long.parseLong(OTHER), user - 1, "他人的搭配");
        assertEquals(
                4,
                jdbc.queryForObject("SELECT count(*) FROM wardrobe_outfit_item WHERE user_id=?", Integer.class, user));
        erasure.purgePersonalRecords(user, "outfit-test@example.invalid");
        assertEquals(
                0,
                jdbc.queryForObject("SELECT count(*) FROM wardrobe_outfit_item WHERE user_id=?", Integer.class, user));
        assertEquals(
                0, jdbc.queryForObject("SELECT count(*) FROM wardrobe_outfit WHERE user_id=?", Integer.class, user));
        assertEquals(
                1,
                jdbc.queryForObject("SELECT count(*) FROM wardrobe_outfit WHERE user_id=?", Integer.class, user - 1));
    }
}
