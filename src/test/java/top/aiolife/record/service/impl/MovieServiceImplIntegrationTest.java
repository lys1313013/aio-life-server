package top.aiolife.record.service.impl;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.vo.MovieVO;
import top.aiolife.record.service.IMovieService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * MovieServiceImpl 集成测试
 *
 * @author Lys
 * @date 2026/08/26
 */
class MovieServiceImplIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private IMovieService movieService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void 首页观影按观看时迹添加时间和看完日期跨页排序() {
        jdbc.update("""
                INSERT INTO movie (id, user_id, title, type, status, create_time, start_date, finish_date)
                VALUES
                (801, 1, '模拟片单甲', 1, 'in_progress', '2026-01-05', '2026-01-05', NULL),
                (802, 1, '模拟片单乙', 1, 'in_progress', '2026-01-01', '2026-01-01', NULL),
                (803, 1, '模拟片单丙', 1, 'in_progress', '2026-01-02', '2026-01-15', NULL),
                (804, 1, '模拟片单丁', 1, 'not_started', '2026-01-04', NULL, NULL),
                (805, 1, '模拟片单戊', 1, 'not_started', '2026-01-03', NULL, '2026-02-01'),
                (806, 1, '模拟片单己', 1, 'completed', '2026-01-01', NULL, '2026-03-05'),
                (807, 1, '模拟片单庚', 1, 'completed', '2026-01-02', NULL, '2026-03-04'),
                (808, 1, '模拟片单辛', 1, 'on_hold', '2026-01-01', NULL, NULL)
                """);
        jdbc.update("""
                INSERT INTO time_record (id, user_id, relate_type, relate_id, date, start_minute, end_minute, duration_minutes, is_deleted)
                VALUES
                (901, 1, 2, 801, '2026-01-18', 10, 19, 10, 0),
                (902, 1, 2, 802, '2026-01-18', 20, 29, 10, 0),
                (903, 1, 2, 802, '2026-01-02', 50, 59, 10, 0),
                (904, 2, 2, 801, '2026-01-19', 10, 19, 10, 0),
                (905, 1, 1, 801, '2026-01-19', 20, 29, 10, 0),
                (906, 1, 2, 801, '2026-01-19', 30, 39, 10, 1)
                """);
        var query = new MovieQuery();
        query.setTitle("模拟片单");
        query.setInProgressFirst(true);
        query.setStatuses(
                List.of(ProgressStatusEnum.IN_PROGRESS, ProgressStatusEnum.NOT_STARTED, ProgressStatusEnum.COMPLETED));
        query.setPageSize(4);
        var first = movieService.pageList(query);
        assertEquals(7, first.getTotal());
        assertEquals(
                List.of("802", "801", "803", "804"),
                first.getRecords().stream().map(MovieVO::getId).toList());
        query.setPage(2);
        assertEquals(
                List.of("805", "806", "807"),
                movieService.pageList(query).getRecords().stream()
                        .map(MovieVO::getId)
                        .toList());
        query.setPage(1);
        query.setInProgressFirst(false);
        assertEquals("805", movieService.pageList(query).getRecords().getFirst().getId());
    }

    @Test
    void testSaveRecord_审计字段自动填充() {
        MovieReq req = new MovieReq();
        req.setTitle("测试电影");
        req.setType(1);
        req.setStatus(ProgressStatusEnum.NOT_STARTED);

        movieService.saveRecord(req);

        MovieEntity saved = movieService
                .lambdaQuery()
                .eq(MovieEntity::getUserId, TEST_USER_ID)
                .eq(MovieEntity::getTitle, "测试电影")
                .one();
        assertNotNull(saved, "保存后应能查询到记录");
        assertEquals(TEST_USER_ID, saved.getCreateUser(), "createUser 应为当前登录用户");
        assertEquals(TEST_USER_ID, saved.getUpdateUser(), "updateUser 应为当前登录用户");
        assertNotNull(saved.getCreateTime(), "createTime 不应为空");
        assertNotNull(saved.getUpdateTime(), "updateTime 不应为空");
        assertEquals(0, saved.getIsDeleted(), "isDeleted 应为 0");
    }

    @Test
    void testUpdateRecord_更新审计字段() {
        MovieReq saveReq = new MovieReq();
        saveReq.setTitle("待更新电影");
        saveReq.setType(1);
        saveReq.setStatus(ProgressStatusEnum.NOT_STARTED);
        movieService.saveRecord(saveReq);

        MovieEntity saved = movieService
                .lambdaQuery()
                .eq(MovieEntity::getUserId, TEST_USER_ID)
                .eq(MovieEntity::getTitle, "待更新电影")
                .one();
        assertNotNull(saved);

        MovieReq updateReq = new MovieReq();
        updateReq.setId(saved.getId());
        updateReq.setTitle("已更新电影");
        updateReq.setType(1);
        updateReq.setStatus(ProgressStatusEnum.IN_PROGRESS);
        movieService.updateRecord(updateReq);

        MovieEntity updated = movieService.getById(saved.getId());
        assertEquals("已更新电影", updated.getTitle());
        assertEquals(TEST_USER_ID, updated.getUpdateUser(), "updateUser 应为当前登录用户");
        assertNotNull(updated.getUpdateTime(), "updateTime 不应为空");
        assertFalse(updated.getUpdateTime().isBefore(updated.getCreateTime()), "updateTime 不应早于 createTime");
    }

    @Test
    void 状态切换保留历史日期并区分显式清空和自动补齐() {
        var create = new MovieReq();
        create.setTitle("局部更新测试");
        create.setType(1);
        create.setStatus(ProgressStatusEnum.NOT_STARTED);
        create.setCurrentProgress(10);
        create.setRemark("保留原备注");
        create.setUrl("https://example.com/work");
        var previous = LocalDate.of(2025, 1, 2);
        create.setStartDate(previous);
        var id = movieService.saveRecord(create);

        var status = new MovieReq();
        status.setId(id);
        status.setStatus(ProgressStatusEnum.IN_PROGRESS);
        movieService.updateRecord(status);
        var first = movieService.getById(id);
        assertEquals(previous, first.getStartDate());
        assertEquals(create.getUrl(), first.getUrl());
        assertEquals(create.getRemark(), first.getRemark());

        status.setStatus(ProgressStatusEnum.COMPLETED);
        movieService.updateRecord(status);
        assertNotNull(movieService.getById(id).getFinishDate());

        var clear = new MovieReq();
        clear.setId(id);
        clear.setFinishDate(null);
        clear.setCurrentProgress(0);
        clear.setUrl(null);
        clear.setRemark(null);
        movieService.updateRecord(clear);
        movieService.updateRecord(status);
        var saved = movieService.getById(id);
        assertNull(saved.getFinishDate());
        assertNull(saved.getUrl());
        assertNull(saved.getRemark());
        assertEquals(0, saved.getCurrentProgress());
        assertEquals(previous, saved.getStartDate());
    }
}
