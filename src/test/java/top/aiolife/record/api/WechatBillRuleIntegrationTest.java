package top.aiolife.record.api;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.record.pojo.req.UserDictDataAdminUpdateReq;
import top.aiolife.record.pojo.req.WechatBillRuleSaveReq;
import top.aiolife.record.pojo.req.WechatBillRuleUpdateReq;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.sso.service.SecondaryLockPolicy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WechatBillRuleIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private WechatBillRuleAdminController admin;

    @Autowired
    private WechatBillRuleController importer;

    @Autowired
    private JdbcTemplate db;

    @Autowired
    private UserDictDataService dictionaries;

    private WechatBillRuleSaveReq request(String keyword, long type) {
        var request = new WechatBillRuleSaveReq();
        request.setKeyword(keyword);
        request.setExpenseTypeId(type);
        return request;
    }

    private void seed() {
        db.update("""
                INSERT INTO user_dict_data(id,dict_type,dict_label,user_id,is_enabled) VALUES
                (50101,'exp_type','交通',NULL,1),(50102,'exp_type','出行',NULL,1),
                (50103,'exp_type','私有',1,1),(50104,'pay_type','微信',NULL,1),
                (50105,'exp_type','停用',NULL,0)
                """);
    }

    @Test
    void 管理和导入使用各自的菜单锁() {
        assertEquals(Set.of("/finance/import"), SecondaryLockPolicy.requestMenus("/bill-import/wechat-rules"));
        assertEquals(
                Set.of("/system/wechat-bill-rules"), SecondaryLockPolicy.requestMenus("/system/wechat-bill-rules/123"));
    }

    @Test
    void 新增编辑按最长关键词优先且删除可复用() {
        seed();
        var first = assertSuccessWithData(admin.create(request(" 滴滴 ", 50101), "1"));
        var second = assertSuccessWithData(admin.create(request("滴滴出行", 50102), "1"));
        var third = assertSuccessWithData(admin.create(request("代驾", 50101), "1"));
        assertEquals("滴滴", first.getKeyword());
        assertEquals(List.of(second, first, third), assertSuccessWithData(importer.rules()));
        var edit = new WechatBillRuleUpdateReq();
        edit.setKeyword("滴滴打车");
        edit.setExpenseTypeId(50101L);
        var updated = assertSuccessWithData(admin.update(second.getId().toString(), edit, "2"));
        assertEquals(updated, assertSuccessWithData(admin.list()).getFirst());
        assertSuccess(admin.delete(first.getId().toString(), "2"));
        assertFalse(assertSuccessWithData(importer.rules()).contains(first));
        assertEquals(
                2L,
                db.queryForObject(
                        "SELECT update_user FROM wechat_bill_rule WHERE id=? AND is_deleted=1",
                        Long.class,
                        first.getId()));
        assertSuccess(admin.create(request("滴滴", 50101), "1"));
    }

    @Test
    void 组合优先于更长的单条件且允许清空部分字段() {
        seed();
        var single = assertSuccessWithData(admin.create(request("模拟平台支付网络公司", 50101), "1"));
        var req = request(" 模拟 ", 50101);
        req.setGoodsKeyword(" 打车 ");
        var pair = assertSuccessWithData(admin.create(req, "1"));
        req.setTransactionTypeKeyword(" 消费 ");
        var triple = assertSuccessWithData(admin.create(req, "1"));
        assertEquals("打车", triple.getGoodsKeyword());
        assertEquals("消费", triple.getTransactionTypeKeyword());
        assertEquals(List.of(triple, pair, single), assertSuccessWithData(importer.rules()));
        req.setKeyword(null);
        req.setGoodsKeyword(" ");
        var edit = new WechatBillRuleUpdateReq();
        edit.setKeyword(null);
        edit.setGoodsKeyword(" ");
        var updated = assertSuccessWithData(admin.update(triple.getId().toString(), edit, "1"));
        assertEquals("", updated.getKeyword());
        assertEquals("", updated.getGoodsKeyword());
        assertEquals("消费", updated.getTransactionTypeKeyword());
        assertEquals(50101L, updated.getExpenseTypeId());
        edit.setTransactionTypeKeyword(null);
        assertThrows(
                IllegalArgumentException.class,
                () -> admin.update(triple.getId().toString(), edit, "1"));
        assertEquals(List.of(pair, single, updated), assertSuccessWithData(importer.rules()));
        assertThrows(IllegalArgumentException.class, () -> admin.create(request("  ", 50101), "1"));
        assertThrows(IllegalArgumentException.class, () -> admin.create(req, "1"));
    }

    @Test
    void 不能重复配置相同条件() {
        seed();
        admin.create(request("滴滴", 50101), "1");
        var error = assertThrows(IllegalArgumentException.class, () -> admin.create(request(" 滴滴 ", 50102), "1"));
        assertTrue(error.getMessage().contains("相同条件的规则已存在"));
    }

    @Test
    void 仅公共支出类型可选且停用不再导入() {
        seed();
        assertFalse(assertSuccessWithData(admin.types()).stream().anyMatch(row -> row.getId() == 50103L));
        for (long type : List.of(50103L, 50104L, 50105L, 50106L)) {
            assertThrows(IllegalArgumentException.class, () -> admin.create(request("模拟", type), "1"));
        }
        var saved = assertSuccessWithData(admin.create(request("滴滴", 50101), "1"));
        db.update("UPDATE user_dict_data SET is_enabled=0 WHERE id=50101");
        assertTrue(assertSuccessWithData(admin.list()).contains(saved));
        assertFalse(assertSuccessWithData(importer.rules()).contains(saved));
        assertThrows(IllegalArgumentException.class, () -> dictionaries.deleteBaseDictData(50101L));
        var changes = new UserDictDataAdminUpdateReq();
        changes.setDictType("pay_type");
        assertThrows(IllegalArgumentException.class, () -> dictionaries.updateBaseDictData(50101L, changes));
    }
}
