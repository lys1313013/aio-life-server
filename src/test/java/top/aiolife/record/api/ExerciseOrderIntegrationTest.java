package top.aiolife.record.api;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.record.service.UserDictDataService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 不使用测试外层事务，确认服务返回后的回滚、提交和缓存可见性。 */
@RecordApplicationTest
class ExerciseOrderIntegrationTest {
    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserDictDataService dictionaries;

    @Autowired
    UserDictDataCache cache;

    private static final long USER = 98261226001L;
    private static final long GROUP = 9826122600100L;
    private static final String TYPE = "exercise_type";

    private List<Long> children() {
        return dictionaries.listUserVisibleDictData(USER, TYPE, true).stream()
                .filter(row -> Long.valueOf(GROUP).equals(row.getParentId()))
                .map(row -> row.getId())
                .toList();
    }

    @Test
    void 跨页排序遇到后续冲突整体回滚_成功提交后刷新缓存() {
        jdbc.update(
                "INSERT INTO user_dict_data(id,user_id,dict_type,dict_label) VALUES(?,?,?,'排序测试分组')",
                GROUP,
                USER,
                TYPE);
        try {
            jdbc.update("""
                    INSERT INTO user_dict_data(id,user_id,parent_id,dict_type,dict_label,sort_order,is_readonly)
                    SELECT ?::bigint+i,?::bigint,?::bigint,'exercise_type','排序测试'||i,
                           LEAST(i,201)*10, CASE WHEN i=202 THEN 1 ELSE 0 END
                    FROM generate_series(1,202) i
                    """, GROUP, USER, GROUP);
            var original = children();
            assertEquals(202, original.size());
            // 前两百项已参与写入，末尾只读项的重复序号无法调整，必须一起回滚。
            var error = assertThrows(
                    IllegalArgumentException.class,
                    () -> dictionaries.reSortForUser(USER, TYPE, GROUP + 201, GROUP + 1, "before"));
            assertEquals("排序值冲突，请先调整分类序号", error.getMessage());
            assertEquals(original, jdbc.queryForList("""
                    SELECT id FROM user_dict_data WHERE user_id=? AND parent_id=? ORDER BY sort_order,id
                    """, Long.class, USER, GROUP));
            assertEquals(original, children());
            jdbc.update("UPDATE user_dict_data SET sort_order=2020 WHERE user_id=? AND id=?", USER, GROUP + 202);
            var saved = dictionaries.reSortForUser(USER, TYPE, GROUP + 201, GROUP + 1, "before");
            assertEquals(GROUP + 201, saved.getFirst().getId());
            assertEquals(saved.stream().map(item -> item.getId()).toList(), children());
        } finally {
            jdbc.update("DELETE FROM user_dict_data WHERE user_id=? AND (parent_id=? OR id=?)", USER, GROUP, GROUP);
            cache.evictAfterCommit(USER, TYPE);
        }
    }
}
