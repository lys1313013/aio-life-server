package top.aiolife.database;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.mapper.IAnniversaryRecordMapper;
import top.aiolife.record.mapper.IGoalMapper;
import top.aiolife.record.mapper.IMemoMapper;
import top.aiolife.record.mapper.IMilestoneMapper;
import top.aiolife.record.pojo.req.AnniversaryRecordUpdateReq;
import top.aiolife.record.pojo.req.GoalUpdateReq;
import top.aiolife.record.pojo.req.MemoUpdateReq;
import top.aiolife.record.pojo.req.MilestoneUpdateReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.ThoughtUpdateReq;
import top.aiolife.record.service.GoalProgressEvaluator;
import top.aiolife.record.service.impl.AnniversaryRecordServiceImpl;
import top.aiolife.record.service.impl.GoalServiceImpl;
import top.aiolife.record.service.impl.MemoServiceImpl;
import top.aiolife.record.service.impl.MilestoneServicesImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ActiveProfiles("test")
@SpringBootTest(
        classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class RecordPartialUpdateTest {
    @Autowired
    JdbcTemplate db;

    @Autowired
    IGoalMapper goals;

    @Autowired
    IMilestoneMapper milestones;

    @Autowired
    IAnniversaryRecordMapper anniversaries;

    @Autowired
    IMemoMapper memos;

    private final ObjectMapper json = JsonConfig.apiMapper();

    private long createUser() {
        long id = IdWorker.getId();
        db.update("INSERT INTO sys_user(id, username, nickname) VALUES (?, ?, ?)", id, "patch" + id, "测试");
        return id;
    }

    @Test
    void 手动目标区分省略清空零值与空标签() throws Exception {
        long user = createUser(), id = IdWorker.getId();
        db.update("""
                INSERT INTO goal(id,user_id,title,current_value,target_value,start_date,end_date,tags,is_pinned)
                VALUES (?,?,'原目标',4,10,'2026-01-01','2026-12-31','["阅读"]',1)
                """, id, user);
        var service = new GoalServiceImpl(new GoalProgressEvaluator(json, null));
        ReflectionTestUtils.setField(service, "baseMapper", goals);
        var patch = json.readValue("""
                {"currentValue":0,"targetValue":null,"isPinned":0,"endDate":null,"tags":[]}
                """, GoalUpdateReq.class);
        patch.setId(id);
        var row = service.updateForUser(user, patch);
        assertEquals("原目标", row.getTitle());
        assertEquals(0, row.getCurrentValue().compareTo(BigDecimal.ZERO));
        assertNull(row.getTargetValue());
        assertEquals(0, row.getIsPinned());
        assertNotNull(row.getStartDate());
        assertNull(row.getEndDate());
        assertEquals(List.of(), row.getTags());
        var clear = json.readValue("{\"currentValue\":null,\"tags\":null}", GoalUpdateReq.class);
        clear.setId(id);
        var cleared = service.updateForUser(user, clear);
        assertNull(cleared.getCurrentValue());
        assertNull(cleared.getTags());
    }

    @Test
    void 自动目标按合并后的配置校验并在切回手动时清空查询() throws Exception {
        long user = createUser(), id = IdWorker.getId();
        db.update("""
                INSERT INTO goal(id,user_id,title,progress_mode,progress_query,progress_value_path,
                                 progress_variables,target_value,current_value,progress_checked_at)
                VALUES (?,?,'统计','graphql','query { total }','total','{"n":1}',10,4,CURRENT_TIMESTAMP)
                """, id, user);
        var service = new GoalServiceImpl(new GoalProgressEvaluator(json, null));
        ReflectionTestUtils.setField(service, "baseMapper", goals);
        var edit = new GoalUpdateReq();
        edit.setId(id);
        edit.setTitle("更新标题");
        var same = service.updateForUser(user, edit);
        assertNotNull(same.getProgressCheckedAt());
        assertEquals(0, same.getCurrentValue().compareTo(BigDecimal.valueOf(4)));
        edit.setProgressVariables(null);
        var changed = service.updateForUser(user, edit);
        assertNull(changed.getProgressVariables());
        assertNull(changed.getCurrentValue());
        assertNull(changed.getProgressCheckedAt());
        edit.setProgressQuery(null);
        assertThrows(IllegalArgumentException.class, () -> service.updateForUser(user, edit));
        edit.setProgressMode("manual");
        edit.setCurrentValue(BigDecimal.ZERO);
        var manual = service.updateForUser(user, edit);
        assertNull(manual.getProgressQuery());
        assertNull(manual.getProgressValuePath());
        assertEquals(0, manual.getCurrentValue().compareTo(BigDecimal.ZERO));
    }

    @Test
    void 纪念日和里程碑保留未提交内容并返回更新后的记录() throws Exception {
        long user = createUser(), id = IdWorker.getId();
        db.update("""
                INSERT INTO anniversary_record(id,user_id,title,target_date,type,icon,remark)
                VALUES (?,?,'纪念日','2026-01-01','countdown','图标','备注')
                """, id, user);
        var events = new AnniversaryRecordServiceImpl();
        ReflectionTestUtils.setField(events, "baseMapper", anniversaries);
        var patch = json.readValue("{\"remark\":null}", AnniversaryRecordUpdateReq.class);
        patch.setId(id);
        var event = events.updateForUser(user, patch);
        assertNull(event.getRemark());
        assertEquals("图标", event.getIcon());
        assertEquals("countdown", event.getType());

        db.update("""
                INSERT INTO milestone(id,user_id,title,date,end_date,description,tags)
                VALUES (?,?,'里程碑','2026-01-01','2026-02-01','内容','["工作"]')
                """, id, user);
        var service = new MilestoneServicesImpl();
        ReflectionTestUtils.setField(service, "baseMapper", milestones);
        var change = json.readValue("{\"description\":null,\"tags\":[]}", MilestoneUpdateReq.class);
        change.setId(id);
        assertThrows(IllegalArgumentException.class, () -> service.updateForUser(user + 1, change));
        var result = service.updateForUser(user, change);
        assertEquals("里程碑", result.getTitle());
        assertNotNull(result.getEndDate());
        assertNull(result.getDescription());
        assertEquals(List.of(), result.getTags());
    }

    @Test
    void 取消收藏不改变内容时间且显式清空笔记标题保留正文() throws Exception {
        long user = createUser(), id = IdWorker.getId();
        db.update("""
                INSERT INTO memo(id,user_id,title,content,favorite,update_time)
                VALUES (?,?,'标题','正文',1,'2026-01-01')
                """, id, user);
        var service = new MemoServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", memos);
        var before = service.getOwned(user, id);
        service.updateForUser(user, id, json.readValue("{\"favorite\":false}", MemoUpdateReq.class));
        var toggled = service.getOwned(user, id);
        assertFalse(toggled.getFavorite());
        assertEquals(before.getUpdateTime(), toggled.getUpdateTime());
        service.updateForUser(user, id, json.readValue("{\"title\":null}", MemoUpdateReq.class));
        var row = service.getOwned(user, id);
        assertNull(row.getTitle());
        assertEquals("正文", row.getContent());
    }

    @Test
    void 可省略的状态拒绝显式空值且闪念备注允许清空() throws Exception {
        assertThrows(JacksonException.class, () -> json.readValue("{\"status\":null}", GoalUpdateReq.class));
        assertThrows(JacksonException.class, () -> json.readValue("{\"favorite\":null}", MemoUpdateReq.class));
        assertThrows(JacksonException.class, () -> json.readValue("{\"date\":null}", MilestoneUpdateReq.class));
        assertThrows(JacksonException.class, () -> json.readValue("{\"type\":null}", AnniversaryRecordUpdateReq.class));
        assertThrows(JacksonException.class, () -> json.readValue("{\"content\":null}", ThoughtUpdateReq.class));
        assertThrows(JacksonException.class, () -> json.readValue("{\"isStarred\":null}", TaskStateReq.class));
        var thought =
                json.readValue("{\"remark\":null,\"hiddenContent\":false,\"isPinned\":0}", ThoughtUpdateReq.class);
        assertEquals("", thought.getRemark());
        assertFalse(thought.getHiddenContent());
        assertEquals(0, thought.getIsPinned());
    }
}
