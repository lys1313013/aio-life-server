package top.aiolife.record.api;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import top.aiolife.core.ApiRequestFixtures;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.enums.RelateTypeEnum;
import top.aiolife.record.pojo.query.TimeRecordQuery;
import top.aiolife.record.pojo.query.TimeWeekQuery;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.ITimeRecordService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TimeRecordController 集成测试
 * 用于验证 SQL 脚本执行是否正确
 *
 * @author Lys
 * @date 2026/05/23
 */
class TimeRecordControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private TimeRecordController timeRecordController;

    @Autowired
    private ITimeRecordMapper timeRecordMapper;

    @Autowired
    private ITimeRecordService timeRecordService;

    @Autowired
    private IReadRecordService readRecordService;

    @Autowired
    private IMovieService movieService;

    @Test
    void testSaveTimeRecord_只更新本人关联的阅读状态() {
        ReadRecordEntity other = new ReadRecordEntity();
        other.setTitle("其他用户的阅读");
        other.setType(1);
        other.setStatus(ProgressStatusEnum.NOT_STARTED);
        other.setUserId(2L);
        other.fillCreateCommonField(2L);
        readRecordService.save(other);

        ReadRecordEntity own = new ReadRecordEntity();
        own.setTitle("自己的阅读");
        own.setType(1);
        own.setStatus(ProgressStatusEnum.NOT_STARTED);
        own.setUserId(TEST_USER_ID);
        own.fillCreateCommonField(TEST_USER_ID);
        readRecordService.save(own);

        TimeRecordReq foreignReq = timeRecordReq();
        foreignReq.setRelateType(RelateTypeEnum.READ.getValue());
        foreignReq.setRelateId(other.getId());
        assertThrows(IllegalArgumentException.class, () -> timeRecordService.saveTimeRecord(TEST_USER_ID, foreignReq));
        foreignReq.setRelateId(Long.MAX_VALUE);
        assertThrows(IllegalArgumentException.class, () -> timeRecordService.saveTimeRecord(TEST_USER_ID, foreignReq));
        foreignReq.setRelateType(7);
        assertThrows(IllegalArgumentException.class, () -> timeRecordService.saveTimeRecord(TEST_USER_ID, foreignReq));
        assertEquals(
                ProgressStatusEnum.NOT_STARTED,
                readRecordService.getById(other.getId()).getStatus());

        TimeRecordReq ownReq = timeRecordReq();
        ownReq.setRelateType(RelateTypeEnum.READ.getValue());
        ownReq.setRelateId(own.getId());
        timeRecordService.saveTimeRecord(TEST_USER_ID, ownReq);
        assertEquals(
                ProgressStatusEnum.IN_PROGRESS,
                readRecordService.getById(own.getId()).getStatus());
    }

    @Test
    void testUpdateTimeRecord_只更新本人关联的影视状态() {
        MovieEntity other = new MovieEntity();
        other.setTitle("其他用户的影视");
        other.setType(1);
        other.setStatus(ProgressStatusEnum.NOT_STARTED);
        other.setUserId(2L);
        other.fillCreateCommonField(2L);
        movieService.save(other);

        MovieEntity own = new MovieEntity();
        own.setTitle("自己的影视");
        own.setType(1);
        own.setStatus(ProgressStatusEnum.NOT_STARTED);
        own.setUserId(TEST_USER_ID);
        own.fillCreateCommonField(TEST_USER_ID);
        movieService.save(own);

        TimeRecordReq req = timeRecordReq();
        req.setId(timeRecordService.saveTimeRecord(TEST_USER_ID, req));
        req.setRelateType(RelateTypeEnum.MOVIE.getValue());
        req.setRelateId(other.getId());
        assertThrows(IllegalArgumentException.class, () -> timeRecordService.updateTimeRecord(TEST_USER_ID, req));
        assertNull(timeRecordMapper.selectById(Long.valueOf(req.getId())).getRelateId());
        assertEquals(
                ProgressStatusEnum.NOT_STARTED,
                movieService.getById(other.getId()).getStatus());

        req.setRelateId(own.getId());
        timeRecordService.updateTimeRecord(TEST_USER_ID, req);
        assertEquals(
                ProgressStatusEnum.IN_PROGRESS,
                movieService.getById(own.getId()).getStatus());
        timeRecordService.updateTimeRecord(TEST_USER_ID, req);
        assertEquals(
                own.getId(),
                timeRecordMapper.selectById(Long.valueOf(req.getId())).getRelateId());
        movieService.removeById(own.getId());
        assertThrows(IllegalArgumentException.class, () -> timeRecordService.updateTimeRecord(TEST_USER_ID, req));
        req.setRelateId(null);
        req.setRelateType(null);
        timeRecordService.updateTimeRecord(TEST_USER_ID, req);
        assertNull(timeRecordMapper.selectById(Long.valueOf(req.getId())).getRelateId());
    }

    private TimeRecordReq timeRecordReq() {
        TimeRecordReq req = new TimeRecordReq();
        req.setDate(LocalDate.now());
        req.setStartMinute(540);
        req.setEndMinute(569);
        req.setTitle("关联状态归属测试");
        return req;
    }

    @Test
    void testQuery_查询时间记录() {
        long id = Math.abs(System.nanoTime());
        timeRecordMapper.insert(createTimeRecord(id, LocalDate.now()));

        var query = new TimeRecordQuery();
        query.setDate(LocalDate.now());
        var response = timeRecordController.query(String.valueOf(TEST_USER_ID), query);
        assertSuccess(response);
        var records = response.getData();
        assertNotNull(records);
        boolean found = records.stream().anyMatch(r -> String.valueOf(id).equals(r.getId()));
        assertTrue(found, "应该包含刚才插入的记录");
    }

    @Test
    void testQueryByDateRange_按日期范围查询() {
        long id = Math.abs(System.nanoTime());
        timeRecordMapper.insert(createTimeRecord(id, LocalDate.now()));

        CommonQuery<TimeWeekQuery> query = new CommonQuery<>();
        query.setPage(1);
        query.setPageSize(100);
        TimeWeekQuery condition = new TimeWeekQuery();
        condition.setStartDate(LocalDate.now().minusDays(1));
        condition.setEndDate(LocalDate.now().plusDays(1));
        query.setCondition(condition);

        var response = timeRecordController.queryByDateRange(
                String.valueOf(TEST_USER_ID), ApiRequestFixtures.query(query, TimeWeekQuery.class));
        assertSuccess(response);
        var list = response.getData();
        assertNotNull(list);
    }

    @Test
    void testGetById_根据ID查询() {
        long id = Math.abs(System.nanoTime());
        timeRecordMapper.insert(createTimeRecord(id, LocalDate.now()));

        var response = timeRecordController.getById(String.valueOf(TEST_USER_ID), String.valueOf(id));
        assertSuccess(response);
        assertNotNull(response.getData());
        assertEquals(String.valueOf(id), response.getData().getId());
    }

    private TimeRecordEntity createTimeRecord(long id, LocalDate date) {
        TimeRecordEntity entity = new TimeRecordEntity();
        entity.setId(id);
        entity.setUserId(TEST_USER_ID);
        entity.setCreateUser(TEST_USER_ID);
        entity.setDate(date);
        entity.setStartMinute(540);
        entity.setEndMinute(600);
        entity.setTitle("测试时间记录");
        entity.setCategoryId(1L);
        entity.setDurationMinutes(61);
        return entity;
    }
}
