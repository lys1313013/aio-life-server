package top.aiolife.record.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.service.ITimeTrackerCategoryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TimeTrackerCategoryController 集成测试
 * 用于验证 SQL 脚本执行是否正确
 *
 * @author Lys
 * @date 2026/05/23
 */
class TimeTrackerCategoryControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private TimeTrackerCategoryController timeTrackerCategoryController;

    @Autowired
    private ITimeTrackerCategoryService categoryService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void 删除私人分类后按主键不可见并保留删除人() {
        var entity = createCategory();
        entity.setUserId(TEST_USER_ID);
        categoryService.createCategory(entity, TEST_USER_ID);
        var id = entity.getId();
        assertNotNull(categoryService.getById(id));
        assertSuccess(timeTrackerCategoryController.delete(TEST_USER_ID.toString(), id.toString()));
        assertNull(categoryService.getById(id));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM time_tracker_category
                WHERE id=? AND user_id=? AND is_deleted=1 AND update_user=?
                """, Integer.class, id, TEST_USER_ID, TEST_USER_ID));
    }

    @Test
    void testList_获取分类列表() {
        TimeTrackerCategoryEntity entity = createCategory();
        categoryService.adminCreateCategory(entity);

        var response = timeTrackerCategoryController.list(String.valueOf(TEST_USER_ID));
        assertSuccess(response);
        assertNotNull(response.getData());
        assertTrue(response.getData().size() >= 1);
    }

    @Test
    void testListHidden_获取隐藏分类列表() {
        TimeTrackerCategoryEntity entity = createCategory();
        entity.setIsEnabled(0);
        categoryService.adminCreateCategory(entity);

        var response = timeTrackerCategoryController.listHidden(String.valueOf(TEST_USER_ID));
        assertSuccess(response);
        assertNotNull(response.getData());
    }

    private TimeTrackerCategoryEntity createCategory() {
        TimeTrackerCategoryEntity entity = new TimeTrackerCategoryEntity();
        entity.setName("测试分类_" + System.currentTimeMillis());
        entity.setColor("#3498DB");
        entity.setIcon("mdi:test");
        entity.setIsEnabled(1);
        entity.setIsDeleted(0);
        entity.setSortOrder(0);
        entity.setIsTrackTime(1);
        entity.fillCreateCommonField(TEST_USER_ID);
        return entity;
    }
}
