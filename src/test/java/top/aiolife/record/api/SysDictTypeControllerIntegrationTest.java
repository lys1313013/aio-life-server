package top.aiolife.record.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.exc.InvalidNullException;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.mapper.ISysDictDataMapper;
import top.aiolife.record.mapper.ISysDictTypeMapper;
import top.aiolife.record.pojo.entity.SysDictDataEntity;
import top.aiolife.record.pojo.entity.SysDictTypeEntity;
import top.aiolife.record.pojo.req.SysDictDataUpdateReq;
import top.aiolife.record.pojo.req.SysDictTypeUpdateReq;
import top.aiolife.record.service.ISysDictService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * SysDictTypeController 集成测试
 * 用于验证 SQL 脚本执行是否正确
 *
 * @author Lys
 * @date 2026/05/23
 */
class SysDictTypeControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private SysDictTypeController sysDictTypeController;

    @Autowired
    private ISysDictTypeMapper sysDictTypeMapper;

    @Autowired
    private ISysDictDataMapper dataMapper;

    @Autowired
    private ISysDictService service;

    @Test
    void 字典更新区分省略和显式清空并拒绝非空列的空值() throws Exception {
        var json = JsonConfig.apiMapper();
        var type = createSysDictType(92211L, "fixture_patch_type");
        type.setRemark("说明");
        sysDictTypeMapper.insert(type);
        service.updateSysDictType(type.getId(), json.readValue("""
                {"remark":null,"isEnabled":0}
                """, SysDictTypeUpdateReq.class), TEST_USER_ID);
        var saved = sysDictTypeMapper.selectById(type.getId());
        assertNull(saved.getRemark());
        assertEquals("测试字典", saved.getDictName());
        assertEquals(0, saved.getIsEnabled());

        var row = new SysDictDataEntity();
        row.setDictTypeId(type.getId());
        row.setDictLabel("选项");
        row.setDictValue("item");
        row.setRemark("保留");
        row.setCssClass("原样式");
        row.setSortOrder(5);
        dataMapper.insert(row);
        service.updateSysDictData(row.getId(), json.readValue("""
                {"cssClass":null,"sortOrder":0}
                """, SysDictDataUpdateReq.class), TEST_USER_ID);
        var data = dataMapper.selectById(row.getId());
        assertEquals("保留", data.getRemark());
        assertNull(data.getCssClass());
        assertEquals(0, data.getSortOrder());
        assertThrows(InvalidNullException.class, () -> json.readValue("""
                {"dictValue":null}
                """, SysDictDataUpdateReq.class));
    }

    @Test
    void testGetByDictType_根据类型查询字典() {
        Long id = System.currentTimeMillis() % 1000000 + 900000L;
        String dictType = "test_type_" + id;
        sysDictTypeMapper.insert(createSysDictType(id, dictType));

        var response = sysDictTypeController.queryById(dictType);
        assertSuccess(response);
        assertNotNull(response.getData());
        assertEquals(dictType, response.getData().getSysDictTypeEntity().getDictType());
    }

    private SysDictTypeEntity createSysDictType(Long id, String dictType) {
        SysDictTypeEntity entity = new SysDictTypeEntity();
        entity.setId(id);
        entity.setDictName("测试字典");
        entity.setDictType(dictType);
        entity.setIsEnabled(1);
        return entity;
    }
}
