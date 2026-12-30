package top.aiolife.record.service.impl;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.service.IReadRecordService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * ReadRecordServiceImpl 集成测试
 *
 * @author Lys
 * @date 2026/08/26
 */
class ReadRecordServiceImplIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private IReadRecordService readRecordService;

    @Test
    void testSaveRecord_审计字段自动填充() {
        ReadRecordReq req = new ReadRecordReq();
        req.setTitle("测试书籍");
        req.setStatus(ProgressStatusEnum.NOT_STARTED);

        readRecordService.saveRecord(req);

        ReadRecordEntity saved = readRecordService
                .lambdaQuery()
                .eq(ReadRecordEntity::getUserId, TEST_USER_ID)
                .eq(ReadRecordEntity::getTitle, "测试书籍")
                .one();
        assertNotNull(saved, "保存后应能查询到记录");
        assertEquals(1, saved.getType());
        assertEquals(TEST_USER_ID, saved.getCreateUser(), "createUser 应为当前登录用户");
        assertEquals(TEST_USER_ID, saved.getUpdateUser(), "updateUser 应为当前登录用户");
        assertNotNull(saved.getCreateTime(), "createTime 不应为空");
        assertNotNull(saved.getUpdateTime(), "updateTime 不应为空");
        assertEquals(0, saved.getIsDeleted(), "isDeleted 应为 0");
    }

    @Test
    void testUpdateRecord_更新审计字段() {
        ReadRecordReq saveReq = new ReadRecordReq();
        saveReq.setTitle("待更新书籍");
        saveReq.setType(2);
        saveReq.setStatus(ProgressStatusEnum.NOT_STARTED);
        readRecordService.saveRecord(saveReq);

        ReadRecordEntity saved = readRecordService
                .lambdaQuery()
                .eq(ReadRecordEntity::getUserId, TEST_USER_ID)
                .eq(ReadRecordEntity::getTitle, "待更新书籍")
                .one();
        assertNotNull(saved);

        ReadRecordReq updateReq = new ReadRecordReq();
        updateReq.setId(saved.getId());
        updateReq.setTitle("已更新书籍");
        updateReq.setStatus(ProgressStatusEnum.IN_PROGRESS);
        readRecordService.updateRecord(updateReq);

        ReadRecordEntity updated = readRecordService.getById(saved.getId());
        assertEquals("已更新书籍", updated.getTitle());
        assertEquals(2, updated.getType());
        assertEquals(TEST_USER_ID, updated.getUpdateUser(), "updateUser 应为当前登录用户");
        assertNotNull(updated.getUpdateTime(), "updateTime 不应为空");
        assertFalse(updated.getUpdateTime().isBefore(updated.getCreateTime()), "updateTime 不应早于 createTime");
    }

    @Test
    void 状态切换保留历史日期并区分显式清空和自动补齐() {
        var create = new ReadRecordReq();
        create.setTitle("局部更新测试");
        create.setType(1);
        create.setStatus(ProgressStatusEnum.NOT_STARTED);
        create.setCurrentProgress(10);
        create.setRemark("保留原备注");
        create.setUrl("https://example.com/work");
        var previous = LocalDate.of(2025, 1, 2);
        create.setStartDate(previous);
        var id = readRecordService.saveRecord(create);

        var status = new ReadRecordReq();
        status.setId(id);
        status.setStatus(ProgressStatusEnum.IN_PROGRESS);
        readRecordService.updateRecord(status);
        var first = readRecordService.getById(id);
        assertEquals(previous, first.getStartDate());
        assertEquals(create.getUrl(), first.getUrl());
        assertEquals(create.getRemark(), first.getRemark());

        status.setStatus(ProgressStatusEnum.COMPLETED);
        readRecordService.updateRecord(status);
        assertNotNull(readRecordService.getById(id).getFinishDate());

        var clear = new ReadRecordReq();
        clear.setId(id);
        clear.setFinishDate(null);
        clear.setCurrentProgress(0);
        clear.setUrl(null);
        clear.setRemark(null);
        readRecordService.updateRecord(clear);
        readRecordService.updateRecord(status);
        var saved = readRecordService.getById(id);
        assertNull(saved.getFinishDate());
        assertNull(saved.getUrl());
        assertNull(saved.getRemark());
        assertEquals(0, saved.getCurrentProgress());
        assertEquals(previous, saved.getStartDate());
    }
}
