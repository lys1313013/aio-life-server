package top.aiolife.record.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.ApiRequestFixtures;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.record.mapper.IIncomeMapper;
import top.aiolife.record.pojo.entity.IncomeEntity;
import top.aiolife.record.pojo.query.IncomeQuery;
import top.aiolife.record.pojo.req.IncomeUpdateReq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * IncomeController 集成测试
 * 用于验证 SQL 脚本执行是否正确
 *
 * @author Lys
 * @date 2026/05/23
 */
class IncomeControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private IncomeController incomeController;

    @Autowired
    private IIncomeMapper incomeMapper;

    @Test
    void testQuery_查询收入记录() {
        Long incomeId = System.currentTimeMillis() % 1000000 + 900000L;
        incomeMapper.insert(createIncome(incomeId));

        CommonQuery<IncomeQuery> query = new CommonQuery<>();
        query.setPage(1);
        query.setPageSize(10);
        query.setCondition(new IncomeQuery());

        var response = incomeController.query(
                String.valueOf(TEST_USER_ID), ApiRequestFixtures.query(query, IncomeQuery.class));
        assertSuccess(response);
        assertNotNull(response.getData());
        assertTrue(response.getData().getTotal() >= 1);
    }

    @Test
    void 收入更新区分税额省略零值和清空() throws Exception {
        long id = System.currentTimeMillis() % 1000000 + 900000L;
        var row = createIncome(id);
        row.setTaxAmount(new BigDecimal("2.00"));
        row.setRemark("旧备注");
        incomeMapper.insert(row);
        var json = JsonConfig.apiMapper();
        String user = TEST_USER_ID.toString();
        String key = Long.toString(id);
        assertSuccess(incomeController.update(user, key, json.readValue("""
                {"remark":null,"grossAmount":0}
                """, IncomeUpdateReq.class)));
        var saved = incomeMapper.selectById(id);
        assertNull(saved.getRemark());
        assertEquals(0, saved.getGrossAmount().signum());
        assertEquals(row.getTaxAmount(), saved.getTaxAmount());
        assertSuccess(incomeController.update(user, key, json.readValue("""
                {"taxAmount":0}
                """, IncomeUpdateReq.class)));
        assertEquals(0, incomeMapper.selectById(id).getTaxAmount().signum());
        assertSuccess(incomeController.update(user, key, json.readValue("""
                {"taxAmount":null}
                """, IncomeUpdateReq.class)));
        assertNull(incomeMapper.selectById(id).getTaxAmount());
    }

    @Test
    void testStatisticsByYear_年度统计() {
        Long incomeId = System.currentTimeMillis() % 1000000 + 900000L;
        incomeMapper.insert(createIncome(incomeId));

        var response = incomeController.statisticsByYear(String.valueOf(TEST_USER_ID));
        assertSuccess(response);
        assertNotNull(response.getData());
    }

    @Test
    void testStatisticsByMonth_月度统计() {
        Long incomeId = System.currentTimeMillis() % 1000000 + 900000L;
        incomeMapper.insert(createIncome(incomeId));

        var response = incomeController.statisticsByMonth(String.valueOf(TEST_USER_ID));
        assertSuccess(response);
        assertNotNull(response.getData());
    }

    private IncomeEntity createIncome(Long incomeId) {
        IncomeEntity entity = new IncomeEntity();
        entity.setId(incomeId);
        entity.setUserId(TEST_USER_ID);
        entity.setIncomeTypeId(1L);
        entity.setGrossAmount(BigDecimal.valueOf(100));
        entity.setIncomeDate(LocalDate.now());
        entity.setIsDeleted(0);
        return entity;
    }
}
