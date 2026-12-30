package top.aiolife.record.service;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.req.DoubanBookImportItemReq;
import top.aiolife.record.pojo.req.DoubanBookImportReq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DoubanBookImportIntegrationTest extends BaseIntegrationTest {
    private static final long USER = 77110891L;

    @Autowired
    DoubanBookImportService service;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void 创建模拟账号绑定() {
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES(?,?,?)", USER, "book-import-fixture", "模拟书友");
        jdbc.update(
                "INSERT INTO user_third_party_account(id,user_id,platform,platform_username) VALUES(?,?,'douban','fixture')",
                USER,
                USER);
    }

    @Test
    void 预览只读且按用户和条目判重_重传跳过_覆盖保留空白字段及本地进度() {
        var request = request();
        var items = request.getRecords();
        var completed = items.getFirst();
        completed.setTitle("  文件里的书名  ");
        completed.setPublication("模拟作者 / 模拟出版社 / 2001");
        completed.setAuthor("模拟作者");
        completed.setRating(4);
        completed.setRemark("模拟书评");
        jdbc.update("""
            INSERT INTO creative_work(id,platform,resource_type,external_key,kind,title,metadata_ready_time)
            VALUES (77110892,'douban','book_subject','901','book','豆瓣书名',CURRENT_TIMESTAMP)
            """);
        jdbc.update(
                "INSERT INTO read_record(id,user_id,type,title,url) VALUES(?,?,1,'他人记录',?)",
                USER,
                USER + 1,
                completed.getUrl());
        assertEquals(3, service.preview(USER, request).getNewCount());
        assertEquals(0, count());
        assertEquals(3, service.importRecords(USER, request).getCreatedCount());
        assertEquals(3, service.preview(USER, request).getDuplicateCount());
        assertEquals(3, service.importRecords(USER, request).getSkippedCount());
        var date = completed.getMarkedDate();
        var record = jdbc.queryForMap("SELECT * FROM read_record WHERE user_id=? AND external_key='901'", USER);
        assertEquals("  文件里的书名  ", record.get("title"));
        assertEquals(completed.getPublication(), record.get("publication"));
        assertEquals(4, ((Number) record.get("rating")).intValue());
        assertEquals(date.toString(), record.get("marked_date").toString());
        assertEquals(date.toString(), record.get("finish_date").toString());
        assertNull(record.get("start_date"));
        assertEquals(
                date,
                jdbc.queryForObject(
                        "SELECT start_date FROM read_record WHERE user_id=? AND external_key='902'",
                        LocalDate.class,
                        USER));
        assertNull(jdbc.queryForObject(
                "SELECT finish_date FROM read_record WHERE user_id=? AND external_key='903'", LocalDate.class, USER));
        jdbc.update(
                "UPDATE read_record SET current_progress=12,finish_date='2026-05-01' WHERE user_id=? AND external_key='901'",
                USER);
        request.setDuplicatePolicy("overwrite");
        completed.setTitle("模拟更名");
        completed.setRemark("");
        completed.setPublication(null);
        completed.setRating(null);
        assertEquals(3, service.importRecords(USER, request).getUpdatedCount());
        var updated = jdbc.queryForMap("SELECT * FROM read_record WHERE user_id=? AND external_key='901'", USER);
        assertEquals("模拟更名", updated.get("title"));
        assertEquals(12, updated.get("current_progress"));
        assertEquals(record.get("publication"), updated.get("publication"));
        assertEquals(record.get("remark"), updated.get("remark"));
        assertEquals(record.get("rating"), updated.get("rating"));
        assertEquals("2026-05-01", updated.get("finish_date").toString());
        assertEquals(3, count());
    }

    @Test
    void 账号不匹配或文件内条目重复时整批拒绝() {
        var request = request();
        request.setDoubanUserId("wrong-fixture");
        assertTrue(service.preview(USER, request)
                .getErrors()
                .getFirst()
                .getMessage()
                .contains("账号"));
        assertThrows(IllegalArgumentException.class, () -> service.importRecords(USER, request));
        request.setDoubanUserId("fixture");
        var duplicate = request.getRecords().get(1);
        duplicate.setDoubanSubjectId("901");
        duplicate.setUrl(request.getRecords().getFirst().getUrl());
        assertEquals(3, service.preview(USER, request).getErrors().getFirst().getRowNumber());
        assertThrows(IllegalArgumentException.class, () -> service.importRecords(USER, request));
        assertEquals(0, count());
    }

    @Test
    void 预览后出现历史重复时提交整批拒绝() {
        var request = request();
        assertEquals(3, service.preview(USER, request).getNewCount());
        var url = request.getRecords().getLast().getUrl();
        jdbc.update(
                "INSERT INTO read_record(id,user_id,type,title,url) VALUES(?,?,1,'模拟书一',?),(?,?,1,'模拟书二',?)",
                USER,
                USER,
                url,
                USER + 1,
                USER,
                url);
        var conflict = assertThrows(ResponseStatusException.class, () -> service.importRecords(USER, request));
        assertEquals(409, conflict.getStatusCode().value());
        assertEquals(2, count());
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM read_record WHERE user_id=?", Integer.class, USER);
    }

    private static DoubanBookImportReq request() {
        var req = new DoubanBookImportReq();
        req.setFormat("douban-book-export");
        req.setVersion(1);
        req.setSource("douban");
        req.setDoubanUserId("fixture");
        req.setRecords(List.of(
                item("901", ProgressStatusEnum.COMPLETED),
                item("902", ProgressStatusEnum.IN_PROGRESS),
                item("903", ProgressStatusEnum.NOT_STARTED)));
        return req;
    }

    private static DoubanBookImportItemReq item(String id, ProgressStatusEnum status) {
        var row = new DoubanBookImportItemReq();
        row.setTitle("模拟书籍");
        row.setDoubanSubjectId(id);
        row.setUrl("https://book.douban.com/subject/" + id + "/");
        row.setStatus(status);
        row.setMarkedDate(LocalDate.of(2026, 1, 2));
        return row;
    }
}
