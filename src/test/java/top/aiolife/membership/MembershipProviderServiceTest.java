package top.aiolife.membership;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.membership.api.MembershipController;
import top.aiolife.membership.convertor.MembershipApiConvertor;
import top.aiolife.membership.mapper.IMembershipMapper;
import top.aiolife.membership.mapper.MembershipProviderMapper;
import top.aiolife.membership.pojo.req.MembershipCreateReq;
import top.aiolife.membership.pojo.req.MembershipProviderReq;
import top.aiolife.membership.pojo.req.MembershipReq;
import top.aiolife.membership.service.MembershipIconCatalog;
import top.aiolife.membership.service.MembershipProviderService;
import top.aiolife.membership.service.MembershipRecordWriteService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 隔离 H2、真实 Mapper SQL 与事务，覆盖跨用户边界及并发平台删除。 */
class MembershipProviderServiceTest {
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private MembershipProviderService providers;
    private MembershipRecordWriteService records;
    private IMembershipMapper mapper;
    private MembershipProviderMapper platformMapper;
    private final ObjectMapper json = JsonConfig.apiMapper();

    @BeforeEach
    void setup() throws Exception {
        var ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
        jdbc = new JdbcTemplate(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        String audit =
                ",create_user BIGINT,create_time TIMESTAMP,update_user BIGINT,update_time TIMESTAMP,is_deleted INT DEFAULT 0";
        jdbc.execute(
                "CREATE TABLE membership_provider(id BIGINT PRIMARY KEY,name VARCHAR(100),code VARCHAR(50),category VARCHAR(50),icon_key VARCHAR(64),sort_order INT,is_enabled INT"
                        + audit + ")");
        jdbc.execute(
                "CREATE TABLE membership_record(id BIGINT PRIMARY KEY,user_id BIGINT,name VARCHAR(100),category VARCHAR(50),provider_id BIGINT,provider VARCHAR(100),icon VARCHAR(50),color VARCHAR(50),start_date DATE,expiry_date DATE,price DECIMAL(10,2),billing_cycle VARCHAR(20),monthly_amount DECIMAL(10,2),auto_renew INT,sort_order INT NOT NULL DEFAULT 0,is_pinned SMALLINT NOT NULL DEFAULT 0,remark VARCHAR(500)"
                        + audit + ")");
        jdbc.update(
                "INSERT INTO membership_provider(id,name,code,category,icon_key,sort_order,is_enabled) VALUES(10,'平台A','a','video','bilibili',0,1),(20,'平台B','b','music',NULL,1,0)");
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(IMembershipMapper.class);
        config.addMapper(MembershipProviderMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(config);
        var session = new SqlSessionTemplate(factory.getObject());
        mapper = session.getMapper(IMembershipMapper.class);
        platformMapper = session.getMapper(MembershipProviderMapper.class);
        providers = new MembershipProviderService(platformMapper, mapper, new MembershipIconCatalog(json));
        records = new MembershipRecordWriteService(mapper, providers);
    }

    private MembershipReq req(Long providerId) {
        var req = new MembershipReq();
        req.setProviderId(providerId);
        req.setName("测试会员");
        req.setExpiryDate(LocalDate.now().plusMonths(1));
        return req;
    }

    @Test
    void 订阅固定支持新增和取消且只更新本人记录() {
        assertEquals(0, tx.execute(status -> records.createVO(2, req(null))).getIsPinned());
        var create = new MembershipCreateReq();
        create.setName("固定订阅");
        create.setExpiryDate(LocalDate.now().plusDays(1));
        create.setIsPinned(1);
        var controller = new MembershipController(records);
        var saved = tx.execute(status -> controller.create("1", create).getData());
        assertEquals(1, saved.getIsPinned());
        assertEquals(1, records.listVOs(1).getFirst().getIsPinned());

        var patch = new MembershipReq();
        patch.setId(saved.getId());
        patch.setRemark("只改备注");
        assertEquals(1, tx.execute(status -> records.updateVO(1, patch)).getIsPinned());
        patch.setIsPinned(0);
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.updateVO(2, patch)));
        assertEquals(1, records.detailVO(1, saved.getId()).getIsPinned());
        assertEquals(0, tx.execute(status -> records.updateVO(1, patch)).getIsPinned());
        assertEquals(0, records.detailVO(1, saved.getId()).getIsPinned());
    }

    @Test
    void 到期日不能早于开通日且不能为空() {
        var reversed = req(10L);
        reversed.setStartDate(LocalDate.now().plusMonths(2));
        reversed.setExpiryDate(LocalDate.now().plusMonths(1));
        assertThrows(IllegalArgumentException.class, () -> records.createVO(1, reversed));

        var missing = req(10L);
        missing.setExpiryDate(null);
        assertThrows(IllegalArgumentException.class, () -> records.createVO(1, missing));

        var sameDay = req(10L);
        sameDay.setStartDate(sameDay.getExpiryDate());
        assertEquals(
                sameDay.getExpiryDate(),
                tx.execute(status -> records.createVO(1, sameDay)).getExpiryDate());
    }

    @Test
    void 终生订阅保留买断价格且不计入月均和到期统计() {
        var create = new MembershipCreateReq();
        create.setName("买断");
        create.setBillingCycle("lifetime");
        create.setPrice(new BigDecimal("120.00"));
        var controller = new MembershipController(records);
        var saved = tx.execute(status -> controller.create("1", create).getData());
        assertNull(saved.getExpiryDate());
        assertNull(saved.getRemainingDays());
        assertEquals("active", saved.getStatus());
        assertEquals(0, saved.getAutoRenew());
        assertEquals(new BigDecimal("0.00"), saved.getMonthlyAmount());
        var patch = new MembershipReq();
        patch.setId(saved.getId());
        patch.setRemark("仅改备注");
        var updated = tx.execute(status -> records.updateVO(1, patch));
        assertEquals(create.getPrice(), updated.getPrice());
        assertNull(updated.getExpiryDate());
        var stats = records.stats(1);
        assertEquals(1, stats.getActiveCount());
        assertEquals(0, stats.getExpiringCount());
        assertEquals(0, stats.getExpiredCount());
        assertEquals(0, stats.getExpiringThisMonthCount());
        assertEquals(0, stats.getMonthlyAmount().signum());
        tx.execute(status -> records.createVO(1, req(null)));
        assertEquals(saved.getId(), records.listVOs(1).getLast().getId());
    }

    @Test
    void 周期转终生清空到期日和续费且转回时必须提供有效日期() throws Exception {
        var create = req(null);
        create.setPrice(new BigDecimal("120.00"));
        create.setAutoRenew(1);
        var id = tx.execute(status -> records.createVO(1, create)).getId();
        var clear = json.readValue("{\"expiryDate\":null}", MembershipReq.class);
        clear.setId(id);
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.updateVO(1, clear)));
        var patch = new MembershipReq();
        patch.setId(id);
        patch.setBillingCycle("lifetime");
        var saved = tx.execute(status -> records.updateVO(1, patch));
        assertNull(saved.getExpiryDate());
        assertNull(saved.getRemainingDays());
        assertEquals(0, saved.getAutoRenew());
        assertEquals(0, saved.getMonthlyAmount().signum());
        var annual = new MembershipReq();
        annual.setId(id);
        annual.setBillingCycle("year");
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.updateVO(1, annual)));
        annual.setExpiryDate(LocalDate.now().plusYears(1));
        var restored = tx.execute(status -> records.updateVO(1, annual));
        assertEquals(annual.getExpiryDate(), restored.getExpiryDate());
        assertEquals(new BigDecimal("10.00"), restored.getMonthlyAmount());
    }

    @ParameterizedTest
    @CsvSource({
        "week, 428.57", "two_weeks, 214.29", "month, 100.00", "two_months, 50.00",
        "quarter, 33.33", "half_year, 16.67", "year, 8.33", "two_years, 4.17",
        "three_years, 2.78", "five_years, 1.67"
    })
    void testCreateVO_按计费周期折算月均并回读(String cycle, BigDecimal expected) {
        var request = req(null);
        request.setPrice(new BigDecimal("100"));
        request.setBillingCycle(cycle);
        var created = tx.execute(status -> records.createVO(1, request));
        var detail = records.detailVO(1, created.getId());
        assertEquals(cycle, detail.getBillingCycle());
        assertEquals(expected, detail.getMonthlyAmount());
    }

    @Test
    void testUpdateVO_仅变更周期按原价格折算且拒绝未知周期() {
        var request = req(null);
        request.setPrice(new BigDecimal("2.01"));
        var created = tx.execute(status -> records.createVO(1, request));
        assertEquals("month", created.getBillingCycle());
        var patch = new MembershipReq();
        patch.setId(created.getId());
        patch.setBillingCycle("two_months");
        var updated = tx.execute(status -> records.updateVO(1, patch));
        assertEquals("two_months", updated.getBillingCycle());
        assertEquals(new BigDecimal("1.01"), updated.getMonthlyAmount());
        patch.setBillingCycle("invalid");
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.updateVO(1, patch)));
    }

    @Test
    void 只改备注保留年付费用并使用已有周期重算新价格() {
        var request = req(null);
        request.setBillingCycle("year");
        request.setPrice(new BigDecimal("120"));
        request.setMonthlyAmount(new BigDecimal("8.00"));
        var created = tx.execute(status -> records.createVO(1, request));
        var patch = new MembershipReq();
        patch.setId(created.getId());
        patch.setRemark("更新备注");
        var updated = tx.execute(status -> records.updateVO(1, patch));
        assertEquals(created.getExpiryDate(), updated.getExpiryDate());
        assertEquals("year", updated.getBillingCycle());
        assertEquals(new BigDecimal("8.00"), updated.getMonthlyAmount());
        patch.setPrice(new BigDecimal("240"));
        assertEquals(
                new BigDecimal("20.00"),
                tx.execute(status -> records.updateVO(1, patch)).getMonthlyAmount());
    }

    @Test
    void 全部旧记录未关联平台仍能正常查询列表() {
        tx.execute(status -> records.create(1, req(null)));
        var controller = new MembershipController(records);
        var result = controller.list("1").getData();
        assertEquals(1, result.size());
        assertNull(result.getFirst().getProviderId());
        assertNull(result.getFirst().getProviderIconKey());
        assertNull(result.getFirst().getProviderIconColor());
    }

    @Test
    void 图标主色随平台更新且不覆盖订阅配色() {
        var create = req(10L);
        create.setColor("#112233");
        var saved = tx.execute(status -> records.createVO(1, create));
        assertEquals("#00A1D6", providers.list(true).getFirst().getIconColor());
        assertEquals("#00A1D6", saved.getProviderIconColor());
        assertEquals("#112233", saved.getColor());

        var platform = new MembershipProviderReq();
        platform.setName("平台A");
        platform.setCategory("video");
        platform.setIconKey("xunlei");
        assertEquals(
                "#4086FF",
                tx.execute(status -> providers.save(9, 10L, platform)).getIconColor());
        var listed = records.listVOs(1).getFirst();
        assertEquals("xunlei", listed.getProviderIconKey());
        assertEquals("#4086FF", listed.getProviderIconColor());
        assertEquals("#4086FF", records.detailVO(1, saved.getId()).getProviderIconColor());
        var patch = new MembershipReq();
        patch.setId(saved.getId());
        patch.setRemark("只改备注");
        var updated = tx.execute(status -> records.updateVO(1, patch));
        assertEquals("#4086FF", updated.getProviderIconColor());
        assertEquals("#112233", updated.getColor());

        platform.setIconKey(null);
        assertNull(tx.execute(status -> providers.save(9, 10L, platform)).getIconColor());
        var cleared = records.detailVO(1, saved.getId());
        assertNull(cleared.getProviderIconColor());
        assertEquals("#112233", cleared.getColor());
    }

    @Test
    void 编辑订阅区分省略显式清空和零值() throws Exception {
        var create = req(null);
        create.setStartDate(LocalDate.now());
        create.setPrice(new BigDecimal("120.00"));
        create.setProvider("自定义");
        create.setRemark("备注");
        create.setIcon("图标");
        create.setColor("#112233");
        create.setAutoRenew(1);
        create.setIsPinned(1);
        var id = tx.execute(status -> records.createVO(1, create)).getId();
        var patch = json.readValue("""
                {"price":0,"autoRenew":0,"isPinned":0}
                """, MembershipReq.class);
        patch.setId(id);
        var keep = tx.execute(status -> records.updateVO(1, patch));
        assertEquals("备注", keep.getRemark());
        assertEquals("自定义", keep.getProvider());
        assertEquals(LocalDate.now(), keep.getStartDate());
        assertEquals(0, keep.getPrice().signum());
        assertEquals(0, keep.getAutoRenew());
        assertEquals(0, keep.getIsPinned());
        var clear = json.readValue("""
                {"provider":null,"icon":null,"color":null,"startDate":null,"price":null,"remark":null}
                """, MembershipReq.class);
        clear.setExpiryDate(LocalDate.now().minusDays(1));
        clear.setId(id);
        var saved = tx.execute(status -> records.updateVO(1, clear));
        assertNull(saved.getProvider());
        assertNull(saved.getStartDate());
        assertNull(saved.getPrice());
        assertNull(saved.getIcon());
        assertNull(saved.getColor());
        assertNull(saved.getRemark());
        assertEquals(0, saved.getMonthlyAmount().signum());
        for (String field : List.of("name", "category", "monthlyAmount", "autoRenew", "isPinned", "billingCycle")) {
            assertThrows(
                    DatabindException.class, () -> json.readValue("{\"" + field + "\":null}", MembershipReq.class));
        }
    }

    @Test
    void 默认分类可覆盖且平台目录过滤停用项() {
        var created = tx.execute(status -> records.create(1, req(10L)));
        assertEquals("video", created.getCategory());
        assertEquals("平台A", created.getProvider());
        var custom = req(10L);
        custom.setCategory("study");
        assertEquals("study", tx.execute(status -> records.create(1, custom)).getCategory());
        assertEquals(1, providers.list(true).size());
        assertEquals(2, providers.list(false).size());
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.create(1, req(20L))));
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.create(1, req(999L))));
    }

    @Test
    void 省略关联保留而显式空值清除() throws Exception {
        var created = tx.execute(status -> records.create(1, req(10L)));
        var omitted = json.readValue("{\"id\":" + created.getId() + ",\"name\":\"改名\"}", MembershipReq.class);
        assertFalse(omitted.hasProviderId());
        assertEquals(10L, tx.execute(status -> records.update(1, omitted)).getProviderId());
        var cleared = json.readValue("{\"id\":" + created.getId() + ",\"providerId\":null}", MembershipReq.class);
        assertTrue(cleared.hasProviderId());
        assertNull(tx.execute(status -> records.update(1, cleared)).getProviderId());
        var create = new MembershipCreateReq();
        create.setProviderId(10L);
        assertEquals(
                10L,
                MembershipApiConvertor.INSTANCE.fromMembershipCreateReq(create).getProviderId());
        assertFalse(json.writeValueAsString(cleared).contains("providerIdProvided"));
    }

    @Test
    void 停用历史可编辑且不能跨用户编辑或选择新停用平台() {
        var created = tx.execute(status -> records.create(1, req(10L)));
        jdbc.update("UPDATE membership_provider SET is_enabled=0,name='新平台名称' WHERE id=10");
        var edit = req(10L);
        edit.setId(created.getId());
        assertEquals("新平台名称", tx.execute(status -> records.update(1, edit)).getProvider());
        assertEquals("新平台名称", providers.findAll(List.of(10L)).get(10L).getName());
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.update(2, edit)));
        edit.setProviderId(20L);
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.update(1, edit)));
    }

    @Test
    void 引用平台不能删除且图标可清空非法图标被拒绝() {
        var created = tx.execute(status -> records.create(1, req(10L)));
        assertThrows(IllegalArgumentException.class, () -> tx.executeWithoutResult(status -> providers.delete(9, 10L)));
        MembershipProviderReq request = new MembershipProviderReq();
        request.setName("平台A");
        request.setCategory("video");
        tx.execute(status -> providers.save(9, 10L, request));
        assertNull(platformMapper.selectById(10L).getIconKey());
        request.setIconKey("../../application.yml");
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> providers.save(9, 10L, request)));
        mapper.deleteById(created.getId());
        tx.executeWithoutResult(status -> providers.delete(9, 10L));
        assertNull(platformMapper.selectById(10L));
    }

    @Test
    void 新增自动生成唯一编码且保存后再次编辑保持编码() {
        var request = new MembershipProviderReq();
        request.setName(" 新平台 ");
        request.setCategory("other");
        var first = tx.execute(status -> providers.save(9, null, request));
        var second = tx.execute(status -> providers.save(9, null, request));
        assertEquals("新平台", first.getName());
        assertTrue(first.getCode().matches("custom_[a-f0-9]{32}"));
        assertNotEquals(first.getCode(), second.getCode());
        assertEquals(first.getCode(), platformMapper.selectById(first.getId()).getCode());
        request.setName("改名");
        request.setIsEnabled(0);
        var edited = tx.execute(status -> providers.save(9, first.getId(), request));
        assertEquals(first.getCode(), edited.getCode());
        assertEquals(first.getCode(), platformMapper.selectById(first.getId()).getCode());
    }

    @Test
    void 编辑内置平台保持原编码() throws Exception {
        var request =
                json.readValue("{\"name\":\"改名\",\"category\":\"music\",\"isEnabled\":0}", MembershipProviderReq.class);
        var edited = tx.execute(status -> providers.save(9, 10L, request));
        assertEquals("a", edited.getCode());
        assertEquals("a", platformMapper.selectById(10L).getCode());
        assertEquals("music", edited.getCategory());
        assertEquals(0, edited.getIsEnabled());
        var created = tx.execute(status -> providers.save(9, null, request));
        assertTrue(created.getCode().matches("custom_[a-f0-9]{32}"));
    }

    @Test
    void 新增引用先持锁时删除等待提交并拒绝删除() throws Exception {
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var save = pool.submit(() -> tx.execute(status -> {
                providers.lockForRecord(10L, null);
                locked.countDown();
                try {
                    assertTrue(release.await(3, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
                return records.create(1, req(10L));
            }));
            assertTrue(locked.await(3, TimeUnit.SECONDS));
            var deletion = pool.submit(() -> assertThrows(
                    IllegalArgumentException.class, () -> tx.executeWithoutResult(status -> providers.delete(9, 10L))));
            release.countDown();
            assertNotNull(save.get(5, TimeUnit.SECONDS));
            deletion.get(5, TimeUnit.SECONDS);
            assertNotNull(platformMapper.selectById(10L));
        }
    }

    @Test
    void 删除平台先提交后不能新增悬空引用() {
        tx.executeWithoutResult(status -> providers.delete(9, 10L));
        assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> records.create(1, req(10L))));
        assertEquals(0, mapper.selectCount(null));
    }
}
