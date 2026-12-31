package top.aiolife.record.api;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.stp.StpInterface;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.pojo.entity.ExerciseRecordEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.query.ExerciseRecordQuery;
import top.aiolife.record.pojo.query.ExerciseStatisticsQuery;
import top.aiolife.record.pojo.req.ExerciseRecordReq;
import top.aiolife.record.pojo.req.ExerciseRecordUpdateReq;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.pojo.req.UserDictDataAdminUpdateReq;
import top.aiolife.record.pojo.vo.ExerciseTypeVO;
import top.aiolife.record.service.IExerciseRecordService;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.sso.service.SecondaryLockPolicy;
import top.aiolife.support.IsolatedRedis;
import top.aiolife.support.PostgresFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Import(IsolatedRedis.class)
@DirtiesContext
class ExerciseTypeIntegrationTest extends BaseIntegrationTest {
    private static final long USER = 726001L;
    private static final long GROUP = 9007199254741100L;
    private static final long RUN = GROUP + 1;
    private static final long WALK = GROUP + 2;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 24);
    private static SaTokenDao previousDao;
    private static StpInterface previousRoles;

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry properties) throws IOException {
        previousDao = SaManager.getSaTokenDao();
        previousRoles = SaManager.getStpInterface();
        PostgresFixture.register(properties);
    }

    @AfterAll
    static void restoreSaTokenComponents() {
        // 复用原应用上下文的登录用例不能继续访问已停用的隔离 Redis 和角色查询组件。
        SaManager.setSaTokenDao(previousDao);
        SaManager.setStpInterface(previousRoles);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ExerciseRecordController controller;

    @Autowired
    UserDictDataService dictionaries;

    @Autowired
    IExerciseRecordService exercises;

    @Autowired
    ITimeRecordService times;

    @BeforeEach
    void seed() {
        jdbc.execute("""
                INSERT INTO user_dict_data (id,user_id,template_id,parent_id,dict_type,dict_label,is_enabled,extra_data) VALUES
                  (9007199254741100,NULL,NULL,NULL,'exercise_type','模拟分组',1,NULL),
                  (9007199254741101,NULL,NULL,9007199254741100,'exercise_type','长跑',1,'{"aliases":["跑步"]}'),
                  (9007199254741102,726001,NULL,9007199254741100,'exercise_type','走路',1,NULL),
                  (9007199254741103,726002,NULL,9007199254741100,'exercise_type','他人项目',1,NULL),
                  (9007199254741104,726001,9007199254741101,NULL,'exercise_type','晨跑',NULL,'{"measureInMinutes":true}'),
                  (9007199254741105,NULL,NULL,9007199254741100,'exercise_type','停用',0,NULL),
                  (9007199254741106,NULL,NULL,NULL,'device_type','其他字典',1,NULL);
                """);
    }

    private ExerciseRecordEntity save(long id, int days) {
        var row = new ExerciseRecordEntity();
        row.setExerciseDate(DATE.plusDays(days));
        row.setExerciseTypeId(id);
        row.setExerciseCount(10);
        assertTrue(exercises.createForUser(USER, row));
        return row;
    }

    private ExerciseTypeVO type(long id) {
        return assertSuccessWithData(controller.types(Long.toString(USER))).stream()
                .filter(t -> t.getId() == id)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void 连续运动排除未来_同日只算一次_昨天起算并在缺口中止() {
        int offset = (int) (LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toEpochDay() - DATE.toEpochDay());
        save(RUN, offset + 1);
        assertEquals(0, exercises.getConsecutiveExerciseDays(USER));
        save(WALK, offset - 3);
        save(RUN, offset - 1);
        save(WALK, offset - 1);
        assertEquals(1, exercises.getConsecutiveExerciseDays(USER));
        save(RUN, offset);
        assertEquals(2, exercises.getConsecutiveExerciseDays(USER));
    }

    @Test
    void 个人排序只改同级_保留预设及个人配置_拒绝越权和跨组() {
        var result = dictionaries.reSortForUser(USER, "exercise_type", WALK, RUN, "before");
        assertEquals(
                List.of(WALK, RUN, GROUP + 5),
                result.stream().map(row -> row.getId()).toList());
        assertEquals(
                3, result.stream().map(row -> row.getSortOrder()).distinct().count());
        assertEquals("晨跑", type(RUN).getDictLabel());
        assertEquals(0, jdbc.queryForObject("SELECT sort_order FROM user_dict_data WHERE id=?", Integer.class, RUN));
        for (long invalid : List.of(GROUP, GROUP + 3, GROUP + 4, GROUP + 6)) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> dictionaries.reSortForUser(USER, "exercise_type", WALK, invalid, "after"));
        }
    }

    @Test
    void 录入拒绝一级_他人私有_覆盖行_停用_其他字典及未知类型() {
        var valid = save(RUN, 0);
        for (long invalid : List.of(GROUP, GROUP + 3, GROUP + 4, GROUP + 5, GROUP + 6, GROUP + 7)) {
            assertThrows(IllegalArgumentException.class, () -> save(invalid, 1));
            var change = new ExerciseRecordUpdateReq();
            change.setExerciseTypeId(invalid);
            assertThrows(IllegalArgumentException.class, () -> exercises.updateForUser(USER, valid.getId(), change));
        }
        assertEquals(RUN, exercises.getOwnedOrNull(USER, valid.getId()).getExerciseTypeId());
        assertThrows(IllegalArgumentException.class, () -> dictionaries.deleteBaseDictData(RUN));
        assertThrows(IllegalArgumentException.class, () -> dictionaries.deleteBaseDictData(GROUP));
    }

    @Test
    void 时迹只校验新增和改选_停用整组后可编辑既有明细数量() {
        var item = new ExerciseRecordReq();
        item.setExerciseTypeId(RUN);
        var req = new TimeRecordReq();
        req.setDate(DATE);
        req.setStartMinute(120);
        req.setEndMinute(128);
        req.setExercises(List.of(item, item));
        req.setId(times.saveTimeRecord(USER, req));
        long id = Long.parseLong(req.getId());
        var detail = times.getDetail(USER, id);
        req.setExerciseVersion(detail.getExerciseVersion());
        var before = detail.getExercises();
        assertEquals(2, before.size());
        jdbc.update(
                "INSERT INTO user_dict_data(id,user_id,template_id,dict_type,is_enabled) VALUES (726008,?,?,'exercise_type',0)",
                USER,
                GROUP);
        assertEquals(0, type(RUN).getIsEnabled());
        assertEquals(0, type(WALK).getIsEnabled());
        assertFalse(dictionaries.listUserVisibleDictData(USER, "exercise_type").stream()
                .anyMatch(row -> row.getId() == RUN || row.getId() == WALK));
        assertThrows(IllegalArgumentException.class, () -> save(WALK, 3));
        item.setId(before.getFirst().getId().toString());
        req.setExercises(List.of(item));
        item.setExerciseCount(12);
        times.updateTimeRecord(USER, req);
        var saved = times.getDetail(USER, id);
        req.setExerciseVersion(saved.getExerciseVersion());
        var after = saved.getExercises();
        assertEquals(1, after.size());
        assertEquals(12, after.getFirst().getExerciseCount());
        item.setExerciseTypeId(WALK);
        assertThrows(IllegalArgumentException.class, () -> times.updateTimeRecord(USER, req));
        item.setExerciseTypeId(GROUP);
        assertThrows(IllegalArgumentException.class, () -> times.saveTimeRecord(USER, req));
    }

    @Test
    void 运动筛选整组覆盖分页汇总和两种明细_仍按二级归集且保留停用项() {
        save(RUN, 0);
        save(WALK, 0);
        save(WALK, 0);
        jdbc.update("UPDATE user_dict_data SET is_enabled=0 WHERE id=?", WALK);
        var page = new ExerciseRecordQuery();
        page.setExerciseTypeId(GROUP);
        assertEquals(3, exercises.pageForUser(USER, page, 1, 2).getTotal());
        var query = new ExerciseStatisticsQuery();
        query.setExerciseTypeId(GROUP);
        var points = exercises.statisticsSummary(USER, query);
        assertEquals(2, points.size());
        assertEquals(3, exercises.statisticsList(USER, query).size());
        assertEquals(3, exercises.lightStatistics(USER, query).size());
        assertEquals(
                20,
                points.stream()
                        .filter(p -> p.getExerciseTypeId() == WALK)
                        .findFirst()
                        .orElseThrow()
                        .getExerciseCount()
                        .intValueExact());
        query.setExerciseTypeId(RUN);
        assertEquals(1, exercises.statisticsSummary(USER, query).size());
        assertTrue(exercises.getDashboardSummary(USER, DATE, 2).getDays().getFirst().getItems().stream()
                .anyMatch(item -> item.getTypeLabel().equals("走路")));
    }

    @Test
    void 目录按用户返回大整数ID与覆盖偏好_常用按不同日期且同日多组只计一次() {
        save(RUN, 0);
        save(RUN, 1);
        save(WALK, 2);
        save(WALK, 2);
        save(WALK, 2);
        var run = type(RUN);
        assertEquals("晨跑", run.getDictLabel());
        assertTrue(run.getExtraData().contains("跑步"));
        assertTrue(run.getExtraData().contains("true"));
        assertEquals(1, run.getFrequentRank());
        assertEquals(2, run.getRecentRank());
        assertEquals(1, type(WALK).getRecentRank());
        assertNull(type(WALK).getFrequentRank());
        var json = JsonConfig.apiMapper().valueToTree(run);
        assertEquals(Long.toString(GROUP), json.get("parentId").stringValue());
        assertEquals(Long.toString(RUN), json.get("id").stringValue());
        assertFalse(exercises.listTypes(USER).stream().anyMatch(t -> t.getId() == GROUP + 3 || t.getId() == GROUP + 4));
        assertTrue(SecondaryLockPolicy.requestMenus("/exerciseRecord/types")
                .containsAll(List.of("/record/exercise", "/profile/category-management")));
    }

    @Test
    void 管理按级分页_拒绝三级与一级分钟设置() {
        assertTrue(DictTypeEnum.supportsChildren("exercise_type"));
        var roots = dictionaries.pageVisibleDictData(USER, "exercise_type", null, null, null, 1, 200);
        assertTrue(roots.getItems().stream().allMatch(row -> row.getParentId() == null));
        assertEquals(
                3,
                dictionaries
                        .pageVisibleDictData(USER, "exercise_type", null, GROUP, null, 1, 20)
                        .getTotal());
        var nested = new UserDictDataEntity();
        nested.setDictType("exercise_type");
        nested.setDictLabel("三级");
        nested.setParentId(RUN);
        assertThrows(IllegalArgumentException.class, () -> dictionaries.createDictData(nested, USER));
        var settings = new UserDictDataAdminUpdateReq();
        settings.setExtraData("{\"measureInMinutes\":true}");
        assertThrows(IllegalArgumentException.class, () -> dictionaries.updateBaseDictData(GROUP, settings));
    }
}
