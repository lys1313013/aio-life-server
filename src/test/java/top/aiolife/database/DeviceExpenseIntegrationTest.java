package top.aiolife.database;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.exc.InvalidNullException;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.record.api.DeviceController;
import top.aiolife.record.api.ExpController;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.enums.LedgerSort;
import top.aiolife.record.mapper.DeviceExpenseMapper;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.record.mapper.UserDictDataMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.entity.DeviceExpenseEntity;
import top.aiolife.record.pojo.entity.ExpenseEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.query.ExpenseQuery;
import top.aiolife.record.pojo.req.DeviceCreateReq;
import top.aiolife.record.pojo.req.DeviceUpdateReq;
import top.aiolife.record.pojo.req.ExpenseCreateReq;
import top.aiolife.record.pojo.req.ExpenseTagBatchReq;
import top.aiolife.record.pojo.req.ExpenseUpdateReq;
import top.aiolife.record.pojo.req.IncomeUpdateReq;
import top.aiolife.record.pojo.req.UserDictDataAdminUpdateReq;
import top.aiolife.record.pojo.req.UserDictDataUpdateReq;
import top.aiolife.record.service.DeviceExpenseService;
import top.aiolife.record.service.ExpenseTagService;
import top.aiolife.record.service.ExpenseTagUsage;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.VideoCoverStorage;
import top.aiolife.record.service.impl.DeviceServiceImpl;
import top.aiolife.record.service.impl.ExpenseServiceImpl;
import top.aiolife.record.service.impl.UserDictDataServiceImpl;
import top.aiolife.tag.pojo.req.UserTagCreateReq;
import top.aiolife.tag.pojo.req.UserTagUpdateReq;
import top.aiolife.tag.service.UserTagService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/** 隔离 PostgreSQL 库中的关联行为，所有夹具由事务回滚。 */
@ActiveProfiles("test")
@SpringBootTest(
        classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import({
    UserDictDataServiceImpl.class,
    ExpenseTagUsage.class,
    ExpenseTagService.class,
    UserTagService.class,
    DeviceExpenseService.class,
    ExpenseServiceImpl.class,
    RecordImageService.class,
    DeviceServiceImpl.class
})
@Transactional
class DeviceExpenseIntegrationTest {
    @Autowired
    private DeviceExpenseService service;

    @Autowired
    private UserTagService tags;

    @Autowired
    private ExpenseTagService expenseTags;

    @Autowired
    private DeviceServiceImpl deviceService;

    @Autowired
    private ExpenseServiceImpl expenseService;

    @Autowired
    private IAttachmentMapper attachments;

    @Autowired
    private IDeviceMapper devices;

    @Autowired
    private IExpenseMapper expenses;

    @MockitoSpyBean
    private DeviceExpenseMapper links;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private UserDictDataService dictionaries;

    @Autowired
    private UserDictDataMapper dictionaryRows;

    @MockitoBean
    private UserDictDataCache dictionaryCache;

    @MockitoBean
    private DistributedLockExecutor dictionaryLocks;

    @MockitoBean
    private VideoCoverStorage storage;

    @Test
    void 新增支出同时关联已有设备或新建设备并保留普通录入() {
        var device = device(1L);
        var existing = draftExpense();
        existing.setDeviceId(device.getId());
        var fresh = draftExpense();
        var newDevice = new DeviceCreateReq();
        newDevice.setName("随支出新建的设备");
        newDevice.setPurchasePrice(new BigDecimal("42.50"));
        fresh.setNewDevice(newDevice);
        assertTrue(service.createExpenses(1L, List.of(existing, fresh, draftExpense())));
        var rows = expenses.selectList(new LambdaQueryWrapper<ExpenseEntity>()
                .eq(ExpenseEntity::getUserId, 1L)
                .eq(ExpenseEntity::getRemark, "新增关联测试")
                .orderByAsc(ExpenseEntity::getId));
        assertEquals(3, rows.size());
        assertEquals(
                device.getId(),
                service.context(1L, rows.get(0).getId()).getDevice().getId());
        assertEquals(
                "随支出新建的设备", service.context(1L, rows.get(1).getId()).getDevice().getName());
        assertNull(service.context(1L, rows.get(2).getId()).getDevice());
        assertNull(rows.getFirst().getTransactionAmount());
        assertEquals(
                new BigDecimal("100.00"), devices.selectById(device.getId()).getPurchasePrice());
    }

    @Test
    void 局部编辑设备保留图片并按已有购买日期校验结束日期() throws Exception {
        var controller = new DeviceController(deviceService, service);
        var device = device(1L);
        device.setPurchaseDate(LocalDate.of(2026, 10, 1));
        devices.updateById(device);
        var attachment = new AttachmentEntity();
        attachment.fillCreateCommonField(1L);
        attachment.setBizType(AttachmentBizType.DEVICE.getBizType());
        attachment.setBizId(device.getId());
        attachment.setStorageObjectId(123L);
        attachments.insert(attachment);
        String id = device.getId().toString();
        var json = JsonConfig.apiMapper();
        controller.update("1", id, json.readValue("{\"remark\":\"新备注\"}", DeviceUpdateReq.class));
        assertEquals(
                attachment.getFileKey(),
                deviceService.getOwnedOrNull(1L, device.getId()).getFileId());
        var invalid = new DeviceUpdateReq();
        invalid.setEndDate(device.getPurchaseDate().minusDays(1));
        assertThrows(ApiException.class, () -> controller.update("1", id, invalid));
        controller.update("1", id, json.readValue("{\"fileId\":null}", DeviceUpdateReq.class));
        assertNull(deviceService.getOwnedOrNull(1L, device.getId()).getFileId());
    }

    @Test
    void 设备清空退役日时使用合并后的购买日期且不回填已清空的值() throws Exception {
        var controller = new DeviceController(deviceService, service);
        var row = device(1L);
        row.setPurchaseDate(LocalDate.of(2026, 1, 1));
        row.setEndDate(LocalDate.of(2026, 2, 1));
        row.setRemark("旧备注");
        devices.updateById(row);
        var json = JsonConfig.apiMapper();
        String id = row.getId().toString();
        var clear = json.readValue("""
                {"purchaseDate":"2026-03-01","endDate":null,"purchasePrice":null}
                """, DeviceUpdateReq.class);
        assertTrue(controller.update("1", id, clear).getData());
        var saved = devices.selectById(row.getId());
        assertEquals(LocalDate.of(2026, 3, 1), saved.getPurchaseDate());
        assertNull(saved.getEndDate());
        assertNull(saved.getPurchasePrice());
        assertEquals("旧备注", saved.getRemark());

        var replace = json.readValue("""
                {"endDate":"2026-04-01","purchasePrice":0,"remark":null}
                """, DeviceUpdateReq.class);
        assertTrue(controller.update("1", id, replace).getData());
        saved = devices.selectById(row.getId());
        assertEquals(LocalDate.of(2026, 4, 1), saved.getEndDate());
        assertEquals(0, saved.getPurchasePrice().signum());
        assertNull(saved.getRemark());
        var omit = json.readValue("""
                {"purchaseDate":null}
                """, DeviceUpdateReq.class);
        assertTrue(controller.update("1", id, omit).getData());
        saved = devices.selectById(row.getId());
        assertNull(saved.getPurchaseDate());
        assertEquals(LocalDate.of(2026, 4, 1), saved.getEndDate());
    }

    @Test
    void 只记日期和真实零点独立入账且编辑可单独补填保留和清除时刻() throws Exception {
        var json = JsonConfig.apiMapper();
        var dateOnly = draftExpense();
        dateOnly.setExpenseTime(null);
        var midnight = draftExpense();
        midnight.setExpenseTime(LocalTime.MIDNIGHT);
        var precise = draftExpense();
        precise.setExpenseTime(LocalTime.of(12, 30, 47));
        long uid = 9817L;
        assertTrue(service.createExpensesWithTransactionCheck(uid, List.of(dateOnly, midnight, precise)));
        var filter = new ExpenseQuery();
        var date = dateOnly.getExpenseDate();
        filter.setStartTime(date.atStartOfDay());
        filter.setEndTimeBefore(date.plusDays(1).atStartOfDay());
        var page = expenseService.pageForUser(uid, filter, 1, 10);
        assertEquals("127.50", page.getTotalAmount());
        var items = page.getItems();
        assertEquals(3, items.size());
        assertEquals(precise.getExpenseTime(), items.getFirst().getExpenseTime());
        assertEquals(
                "00:00:00", json.valueToTree(items.get(1)).path("expenseTime").asString());
        assertFalse(json.valueToTree(items.getLast()).has("expenseTime"));
        assertEquals(
                "2026-11-12",
                json.valueToTree(items.getLast()).path("expenseDate").asString());
        long id = items.getLast().getId();
        assertEquals(date, service.context(uid, id).getDefaults().getPurchaseDate());

        filter.setSort(LedgerSort.DATE_ASC);
        filter.setEndTime(date.atTime(23, 59, 59));
        assertEquals(
                List.of(items.get(1), items.getFirst(), items.getLast()),
                expenseService.pageForUser(uid, filter, 1, 10).getItems());
        assertEquals(
                id,
                expenseService
                        .pageForUser(uid, filter, 2, 2)
                        .getItems()
                        .getFirst()
                        .getId());
        filter.setStartTime(date.atTime(8, 30));
        assertEquals(
                List.of(items.getFirst()),
                expenseService.pageForUser(uid, filter, 1, 10).getItems());
        filter.setStartTime(date.atStartOfDay());
        filter.setEndTimeBefore(date.atTime(precise.getExpenseTime()));
        assertEquals(
                List.of(items.get(1)),
                expenseService.pageForUser(uid, filter, 1, 10).getItems());
        filter.setEndTimeBefore(null);
        filter.setEndTime(date.atStartOfDay());
        assertEquals(
                List.of(items.get(1)),
                expenseService.pageForUser(uid, filter, 1, 10).getItems());

        var fill = json.readValue("{\"expenseTime\":\"09:08:07\"}", ExpenseUpdateReq.class);
        fill.setId(id);
        assertTrue(expenseService.updateForUser(uid, fill));
        var datePatch = new ExpenseUpdateReq();
        datePatch.setId(id);
        datePatch.setExpenseDate(date.plusDays(1));
        assertTrue(expenseService.updateForUser(uid, datePatch));
        assertEquals(LocalTime.of(9, 8, 7), expenses.selectById(id).getExpenseTime());
        var clear = json.readValue("{\"expenseTime\":null}", ExpenseUpdateReq.class);
        clear.setId(id);
        assertTrue(expenseService.updateForUser(uid, clear));
        var saved = expenses.selectById(id);
        assertNull(saved.getExpenseTime());
        assertEquals(date.plusDays(1), saved.getExpenseDate());
    }

    @Test
    void 支出省略支付方式保留原值且可清空备注() throws Exception {
        var row = expense(1L);
        var update = JsonConfig.apiMapper().readValue("""
                {"remark":null,"bookkeepingAmount":0}
                """, ExpenseUpdateReq.class);
        update.setId(row.getId());
        assertTrue(expenseService.updateForUser(1L, update));
        var saved = expenses.selectById(row.getId());
        assertEquals(row.getPayTypeId(), saved.getPayTypeId());
        assertNull(saved.getRemark());
        assertEquals(0, saved.getBookkeepingAmount().signum());
        assertEquals(row.getExpenseDesc(), saved.getExpenseDesc());
        assertEquals(row.getCounterparty(), saved.getCounterparty());
        assertEquals(row.getTransactionAmount(), saved.getTransactionAmount());
    }

    @Test
    void 局部更新非空字段允许省略但拒绝显式空值() {
        var json = JsonConfig.apiMapper();
        for (String field : List.of("name", "rating", "isPinned")) {
            assertThrows(
                    InvalidNullException.class,
                    () -> json.readValue("{\"" + field + "\":null}", DeviceUpdateReq.class));
        }
        for (String field : List.of("bookkeepingAmount", "expenseTypeId", "payTypeId", "expenseDate")) {
            assertThrows(
                    InvalidNullException.class,
                    () -> json.readValue("{\"" + field + "\":null}", ExpenseUpdateReq.class));
        }
        for (String field : List.of("grossAmount", "incomeTypeId", "incomeDate")) {
            assertThrows(
                    InvalidNullException.class,
                    () -> json.readValue("{\"" + field + "\":null}", IncomeUpdateReq.class));
        }
    }

    @Test
    void 支出删除后保存备注或退款均返回业务失败() {
        var controller = new ExpController(expenseService, service);
        var row = expense(1L);
        var update = new ExpenseUpdateReq();
        update.setId(row.getId());
        update.setRemark("新备注");
        assertTrue(service.deleteExpenses(1L, List.of(row.getId())));

        var missing = assertThrows(ApiException.class, () -> controller.update("1", update));
        assertEquals(ResponseCodeConst.COMMON_FAIL, missing.getCode());
        update.setRefundAmount(BigDecimal.ONE);
        var missingOnLock = assertThrows(ApiException.class, () -> controller.update("1", update));
        assertEquals(ResponseCodeConst.COMMON_FAIL, missingOnLock.getCode());
    }

    @Test
    void 设备更新成功返回真且删除后再次保存返回业务失败() {
        var controller = new DeviceController(deviceService, service);
        var row = device(1L);
        var id = row.getId().toString();
        var update = new DeviceUpdateReq();
        update.setRemark("新备注");
        var saved = controller.update("1", id, update);
        assertEquals(ResponseCodeConst.SUCCESS, saved.getCode());
        assertTrue(saved.getData());
        assertTrue(service.deleteDevice(1L, row.getId()));

        var missing = assertThrows(ApiException.class, () -> controller.update("1", id, update));
        assertEquals(ResponseCodeConst.COMMON_FAIL, missing.getCode());
    }

    @Test
    void 无描述和备注时提供空的设备名称供填写() {
        var request = draftExpense();
        request.setRemark(null);
        service.createExpenses(1L, List.of(request));
        var row = expenses.selectOne(new LambdaQueryWrapper<ExpenseEntity>()
                .eq(ExpenseEntity::getUserId, 1L)
                .eq(ExpenseEntity::getExpenseDate, request.getExpenseDate())
                .eq(ExpenseEntity::getExpenseTime, request.getExpenseTime())
                .isNull(ExpenseEntity::getRemark));
        assertEquals("", service.context(1L, row.getId()).getDefaults().getName());
    }

    @Test
    void 退款按累计金额保存且统计不二次扣减并支持清空() throws Exception {
        var controller = new ExpController(expenseService, service);
        var request = draftExpense();
        request.setTransactionAmount(new BigDecimal("60"));
        request.setRefundAmount(new BigDecimal("17.50"));
        controller.saveBatch("9081", List.of(request));
        var page = expenseService.pageForUser(9081L, null, 1, 20);
        var row = page.getItems().getFirst();
        assertEquals(new BigDecimal("17.50"), row.getRefundAmount());
        assertEquals("42.50", page.getTotalAmount());
        var update = new ExpenseUpdateReq();
        update.setId(row.getId());
        update.setRemark("保留原退款");
        assertTrue(controller.update("9081", update).getData());
        assertEquals(row.getRefundAmount(), expenses.selectById(row.getId()).getRefundAmount());
        update.setRefundAmount(new BigDecimal("60"));
        update.setBookkeepingAmount(BigDecimal.ZERO);
        assertTrue(controller.update("9081", update).getData());
        assertEquals("0.00", expenseService.pageForUser(9081L, null, 1, 20).getTotalAmount());
        var clear = JsonConfig.apiMapper().readValue("{\"refundAmount\":null}", ExpenseUpdateReq.class);
        clear.setId(row.getId());
        assertTrue(controller.update("9081", clear).getData());
        assertNull(expenses.selectById(row.getId()).getRefundAmount());
    }

    @Test
    void 部分更新交易金额不能小于已保存的退款() {
        var row = expense(1L);
        row.setRefundAmount(new BigDecimal("10"));
        expenses.updateById(row);
        var change = new ExpenseUpdateReq();
        change.setId(row.getId());
        change.setTransactionAmount(new BigDecimal("9.99"));
        assertThrows(ApiException.class, () -> expenseService.updateForUser(1L, change));
    }

    @Test
    void 批量支出拒绝超过两位小数的退款() {
        var request = draftExpense();
        request.setTransactionAmount(new BigDecimal("60"));
        request.setRefundAmount(new BigDecimal("1.001"));
        assertThrows(ApiException.class, () -> service.createExpenses(1L, List.of(draftExpense(), request)));
    }

    @Test
    void 支出原始交易金额区分未提交零值与清空() throws Exception {
        var controller = new ExpController(expenseService, service);
        var row = expense(1L);
        var json = JsonConfig.apiMapper();
        var update = new ExpenseUpdateReq();
        update.setId(row.getId());
        update.setRemark("只改备注");
        assertTrue(controller.update("1", update).getData());
        assertEquals(new BigDecimal("60.00"), expenses.selectById(row.getId()).getTransactionAmount());
        update.setTransactionAmount(BigDecimal.ZERO);
        assertTrue(controller.update("1", update).getData());
        assertEquals(new BigDecimal("0.00"), expenses.selectById(row.getId()).getTransactionAmount());
        var clear = json.readValue("{\"transactionAmount\":null}", ExpenseUpdateReq.class);
        clear.setId(row.getId());
        assertTrue(controller.update("1", clear).getData());
        assertNull(expenses.selectById(row.getId()).getTransactionAmount());
        assertEquals(
                row.getBookkeepingAmount(), expenses.selectById(row.getId()).getBookkeepingAmount());
    }

    @Test
    void 同时提交已有设备与新设备时拒绝新增支出() {
        var existingDevice = device(1L);
        long expenseCount = expenses.selectCount(null);
        long deviceCount = devices.selectCount(null);
        var newDevice = new DeviceCreateReq();
        newDevice.setName("不应保存的新设备");
        var request = draftExpense();
        request.setDeviceId(existingDevice.getId());
        request.setNewDevice(newDevice);

        var error = assertThrows(ResponseStatusException.class, () -> service.createExpenses(1L, List.of(request)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals(expenseCount, expenses.selectCount(null));
        assertEquals(deviceCount, devices.selectCount(null));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 新增关联失败回滚整笔支出和新设备且不可关联其他用户设备() {
        long expenseCount = expenses.selectCount(null), deviceCount = devices.selectCount(null);
        var request = draftExpense();
        request.setDeviceId(Long.MAX_VALUE);
        assertThrows(ResponseStatusException.class, () -> service.createExpenses(1L, List.of(request)));
        assertEquals(expenseCount, expenses.selectCount(null));
        var transaction = new TransactionTemplate(transactions);
        var foreign = transaction.execute(status -> device(2L));
        try {
            request.setDeviceId(foreign.getId());
            assertThrows(ResponseStatusException.class, () -> service.createExpenses(1L, List.of(request)));
            assertEquals(expenseCount, expenses.selectCount(null));
            request.setDeviceId(null);
            var draft = new DeviceCreateReq();
            draft.setName("不应保存的设备");
            request.setNewDevice(draft);
            doThrow(new IllegalStateException("模拟关联写入失败")).when(links).bind(any(DeviceExpenseEntity.class));
            assertThrows(IllegalStateException.class, () -> service.createExpenses(1L, List.of(request)));
            assertEquals(expenseCount, expenses.selectCount(null));
            assertEquals(deviceCount + 1, devices.selectCount(null));
        } finally {
            transaction.executeWithoutResult(status -> devices.deleteById(foreign.getId()));
        }
    }

    private String createTag(long uid, String name, boolean global) {
        var req = new UserTagCreateReq();
        req.setName(name);
        req.setScope(global ? "GLOBAL" : "SELECTED");
        req.setBizTypes(global ? List.of() : List.of("expense"));
        return tags.create(uid, "expense", req).getId().toString();
    }

    @Test
    void 不可见的历史引用不阻断明细且不计入有标签的支出() {
        long uid = 9866L;
        String foreign = createTag(uid + 1, "他人的标签", true);
        var row = expense(uid);
        row.setTagIds(List.of(foreign));
        expenses.updateById(row);
        var query = new ExpenseQuery();
        query.setTagMatchMode("UNTAGGED");
        var page = expenseService.pageForUser(uid, query, 1, 20);
        assertTrue(page.getItems().getFirst().getTags().isEmpty());
        query.setTagMatchMode("TAGGED");
        assertEquals(0L, expenseService.pageForUser(uid, query, 1, 20).getTotal());
        assertTrue(expenseTags.summary(uid, null).isEmpty());
    }

    @Test
    void 标签手工排序后新增仍追加在末尾() {
        long uid = 9865L;
        String first = createTag(uid, "甲", false);
        String second = createTag(uid, "乙", true);
        tags.reorder(uid, "expense", List.of(second, first));
        String third = createTag(uid, "丙", false);
        assertEquals(
                List.of(second, first, third),
                tags.list(uid, "expense").stream()
                        .map(tag -> tag.getId().toString())
                        .toList());
    }

    @Test
    void 标签筛选按整笔去重且批量操作只改变指定关联() {
        long uid = 9861L;
        String first = createTag(uid, "旅行", true);
        String second = createTag(uid, "聚餐", false);
        var draft = draftExpense();
        draft.setTagIds(List.of(first, second, first));
        service.createExpensesWithTransactionCheck(uid, List.of(draft, draftExpense()));
        var query = new ExpenseQuery();
        query.setTagIds(List.of(first, second));
        var result = expenseService.pageForUser(uid, query, 1, 1);
        assertEquals(1L, result.getTotal());
        assertEquals("42.50", result.getTotalAmount());
        var item = result.getItems().getFirst();
        assertEquals(2, item.getTags().size());
        var summaries = expenseTags.summary(uid, 2026);
        assertEquals(2, summaries.size());
        assertEquals(
                List.of("旅行", "聚餐").stream().sorted().toList(),
                summaries.stream()
                        .map(itemSummary -> itemSummary.getName())
                        .sorted()
                        .toList());
        assertTrue(summaries.stream().allMatch(itemSummary -> "42.50".equals(itemSummary.getTotalAmount())));
        assertTrue(expenseTags.summary(uid, 2025).isEmpty());
        query.setTagMatchMode("ALL");
        assertEquals(1L, expenseService.pageForUser(uid, query, 1, 20).getTotal());
        var batch = new ExpenseTagBatchReq();
        batch.setExpenseIds(List.of(item.getId().toString()));
        batch.setTagIds(List.of(first));
        batch.setAction("REMOVE");
        assertEquals(
                "聚餐",
                expenseTags.batch(uid, batch).getFirst().getTags().getFirst().getName());
        assertEquals(0L, expenseService.pageForUser(uid, query, 1, 20).getTotal());
        query.setTagMatchMode("EXCLUDE");
        assertEquals(1L, expenseService.pageForUser(uid, query, 1, 20).getTotal());
        batch.setAction("ADD");
        expenseTags.batch(uid, batch);
        assertEquals(2, expenseTags.batch(uid, batch).getFirst().getTags().size());
        query.setTagIds(null);
        query.setTagMatchMode("UNTAGGED");
        assertEquals(1L, expenseService.pageForUser(uid, query, 1, 20).getTotal());
    }

    @Test
    void 旧支出保留停用标签且省略与显式清空有区别() throws Exception {
        long uid = 9862L;
        String id = createTag(uid, "历史标签", false);
        var draft = draftExpense();
        draft.setTagIds(List.of(id));
        service.createExpenses(uid, List.of(draft));
        var change = new UserTagUpdateReq();
        change.setIsEnabled(0);
        tags.update(uid, "expense", Long.parseLong(id), change);
        var row = expenseService.pageForUser(uid, null, 1, 20).getItems().getFirst();
        assertEquals(0, row.getTags().getFirst().getIsEnabled());
        var update = new ExpenseUpdateReq();
        update.setId(row.getId());
        update.setRemark("只改备注");
        assertTrue(expenseService.updateForUser(uid, update));
        assertEquals(List.of(id), expenses.selectById(row.getId()).getTagIds());
        assertThrows(
                InvalidNullException.class,
                () -> JsonConfig.apiMapper().readValue("{\"tagIds\":null}", ExpenseUpdateReq.class));
        assertThrows(ApiException.class, () -> tags.remove(uid, "expense", Long.parseLong(id)));
        assertThrows(ApiException.class, () -> service.createExpenses(uid, List.of(draft)));
        update.setTagIds(List.of());
        assertTrue(expenseService.updateForUser(uid, update));
        assertEquals(List.of(), expenses.selectById(row.getId()).getTagIds());
        tags.remove(uid, "expense", Long.parseLong(id));
        assertTrue(tags.list(uid, "expense").isEmpty());
    }

    @Test
    void 指定业务不能为空且全局标签不跨用户() {
        long uid = 9863L;
        String id = createTag(uid, "旅行", true);
        var patch = new UserTagUpdateReq();
        patch.setScope("SELECTED");
        assertThrows(ApiException.class, () -> tags.update(uid, "expense", Long.parseLong(id), patch));
        assertThrows(ApiException.class, () -> createTag(uid, " 旅行 ", false));
        var request = draftExpense();
        request.setTagIds(List.of(id));
        assertThrows(ApiException.class, () -> service.createExpenses(uid + 1, List.of(request)));
        assertTrue(tags.list(uid + 1, "expense").isEmpty());
    }

    private UserDictDataEntity paymentFixture(long uid, String type, Long template, int enabled) {
        var payment = new UserDictDataEntity();
        payment.setUserId(uid);
        payment.setDictType(type);
        payment.setTemplateId(template);
        payment.setDictLabel("支付校验测试");
        payment.setIsEnabled(enabled);
        payment.fillCreateCommonField(uid);
        dictionaryRows.insert(payment);
        return payment;
    }

    @Test
    void 新增及批量导入必须选用本人有效支付方式() {
        long uid = 9891L;
        var invalid = draftExpense();
        invalid.setPayTypeId(null);
        assertThrows(IllegalArgumentException.class, () -> service.createExpenses(uid, List.of(invalid)));
        var other = paymentFixture(uid + 1, "pay_type", null, 1);
        var wrong = paymentFixture(uid, "exp_type", null, 1);
        var disabled = paymentFixture(uid, "pay_type", null, 0);
        var hidden = paymentFixture(uid, "pay_type", 2L, 0);
        for (Long id :
                List.of(0L, Long.MAX_VALUE, other.getId(), wrong.getId(), disabled.getId(), hidden.getId(), 2L)) {
            invalid.setPayTypeId(id);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.createExpensesWithTransactionCheck(uid, List.of(draftExpense(), invalid)));
        }
        assertEquals(
                0L, expenses.selectCount(new LambdaQueryWrapper<ExpenseEntity>().eq(ExpenseEntity::getUserId, uid)));
        var personal = paymentFixture(uid, "pay_type", null, 1);
        var custom = draftExpense();
        custom.setPayTypeId(personal.getId());
        assertTrue(service.createExpensesWithTransactionCheck(uid, List.of(custom, draftExpense(), custom)));
    }

    @Test
    void 支付方式更新拒绝清空或改选停用项且允许保留旧值() {
        long uid = 9892L;
        var row = expense(uid);
        var request = new ExpenseUpdateReq();
        request.setId(row.getId());
        request.setPayTypeId(null);
        assertThrows(ApiException.class, () -> expenseService.updateForUser(uid, request));
        var payment = paymentFixture(uid, "pay_type", null, 1);
        request.setPayTypeId(payment.getId());
        assertTrue(expenseService.updateForUser(uid, request));
        var disable = new UserDictDataUpdateReq();
        disable.setId(payment.getId());
        disable.setIsEnabled(0);
        dictionaries.updateDictData(disable, uid);
        request.setRemark("保留原支付方式");
        assertTrue(expenseService.updateForUser(uid, request));
        assertEquals(payment.getId(), expenses.selectById(row.getId()).getPayTypeId());
        request.setId(expense(uid).getId());
        assertThrows(IllegalArgumentException.class, () -> expenseService.updateForUser(uid, request));
    }

    @Test
    void 已引用支付方式禁止删除和改类且允许停用() {
        long uid = 9893L;
        var row = expense(uid);
        assertThrows(IllegalArgumentException.class, () -> dictionaries.deleteBaseDictData(1L));
        var admin = new UserDictDataAdminUpdateReq();
        admin.setDictType("exp_type");
        assertThrows(IllegalArgumentException.class, () -> dictionaries.updateBaseDictData(1L, admin));
        var personal = paymentFixture(uid, "pay_type", null, 1);
        var patch = new ExpenseUpdateReq();
        patch.setId(row.getId());
        patch.setPayTypeId(personal.getId());
        expenseService.updateForUser(uid, patch);
        var change = new UserDictDataUpdateReq();
        change.setId(personal.getId());
        change.setDictType("income_type");
        assertThrows(IllegalArgumentException.class, () -> dictionaries.updateDictData(change, uid));
        assertThrows(IllegalArgumentException.class, () -> dictionaries.deleteDictData(personal.getId(), uid));
        assertTrue(service.deleteExpenses(uid, List.of(row.getId())));
        assertThrows(IllegalArgumentException.class, () -> dictionaries.deleteDictData(personal.getId(), uid));
        var unused = paymentFixture(uid, "pay_type", null, 1);
        dictionaries.deleteDictData(unused.getId(), uid);
        assertNull(dictionaryRows.selectById(unused.getId()));
    }

    @Test
    void 折叠退款和独立退款均占用同一批次_重叠整批拒绝且不误伤后续退款() {
        var controller = new ExpController(expenseService, service);
        var folded = alipay("T001", 100, 30, "T001_A", "T001_B");
        var separate = alipay("T001_A", -10, 0, "T001_A");
        controller.saveBatch("9911", List.of(folded));
        assertThrows(ApiException.class, () -> controller.saveBatch("9911", List.of(draftExpense(), separate)));
        assertEquals("70.00", expenseService.pageForUser(9911L, null, 1, 20).getTotalAmount());
        var stored = expenses.selectOne(new LambdaQueryWrapper<ExpenseEntity>().eq(ExpenseEntity::getUserId, 9911L));
        assertEquals(folded.getAlipayRefundIds(), stored.getAlipayRefundIds());
        controller.saveBatch("9911", List.of(alipay("T001_C", -5, 0, "T001_C")));
        assertEquals("65.00", expenseService.pageForUser(9911L, null, 1, 20).getTotalAmount());

        controller.saveBatch("9912", List.of(separate));
        assertThrows(ApiException.class, () -> controller.saveBatch("9912", List.of(folded)));
        assertEquals("-10.00", expenseService.pageForUser(9912L, null, 1, 20).getTotalAmount());
        assertTrue(service.deleteExpenses(9911L, List.of(stored.getId())));
        controller.saveBatch("9911", List.of(folded));
        assertEquals("65.00", expenseService.pageForUser(9911L, null, 1, 20).getTotalAmount());
    }

    @Test
    void 不同导入顺序均拦截缺少批次的累计退款_未退款原单仍可跨月单独退款() {
        var controller = new ExpController(expenseService, service);
        var totalOnly = alipay("T002", 100, 30);
        var separate = alipay("T002_A", -30, 0, "T002_A");
        controller.saveBatch("9913", List.of(totalOnly));
        assertThrows(ApiException.class, () -> controller.saveBatch("9913", List.of(separate)));
        controller.saveBatch("9914", List.of(separate));
        assertThrows(ApiException.class, () -> controller.saveBatch("9914", List.of(totalOnly)));
        controller.saveBatch("9914", List.of(alipay("T002", 100, 0)));
        assertEquals("70.00", expenseService.pageForUser(9914L, null, 1, 20).getTotalAmount());
    }

    @Test
    void 同一批次不能跨行或行内重复_退款单号必须对应原单() {
        var controller = new ExpController(expenseService, service);
        var folded = alipay("T003", 100, 30, "T003_A");
        var separate = alipay("T003_A", -30, 0, "T003_A");
        assertThrows(ApiException.class, () -> controller.saveBatch("9915", List.of(folded, separate)));
        for (var invalid : List.of(
                alipay("T003", 100, 30, "T003_A", "T003_A"),
                alipay("T003", 100, 30, "X_A"),
                alipay("T003", 100, 30, "T003_"),
                alipay("T003_A", -30, 0, "T003_B"),
                alipay("T003", 100, 0, "T003_A"))) {
            assertThrows(ApiException.class, () -> controller.saveBatch("9915", List.of(invalid)));
        }
        assertEquals(
                0L, expenses.selectCount(new LambdaQueryWrapper<ExpenseEntity>().eq(ExpenseEntity::getUserId, 9915L)));
    }

    @Test
    void 历史独立退款仅有交易单号也能阻止同批次折叠() {
        var row = expense(9917L);
        row.setTransactionId("T005_A");
        row.setTransactionStatus("退款成功");
        row.setTransactionAmount(new BigDecimal("-30"));
        row.setBookkeepingAmount(new BigDecimal("-30"));
        expenses.updateById(row);
        assertThrows(
                ApiException.class,
                () -> service.createExpensesWithTransactionCheck(9917L, List.of(alipay("T005", 100, 30, "T005_A"))));
        assertEquals("-30.00", expenseService.pageForUser(9917L, null, 1, 20).getTotalAmount());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 折叠与独立退款并发提交同一用户只成功一次() throws Exception {
        long uid = IdWorker.getId();
        var start = new CyclicBarrier(2);
        var rows = List.of(alipay("T004", 100, 30, "T004_A"), alipay("T004_A", -30, 0, "T004_A"));
        var query = new LambdaQueryWrapper<ExpenseEntity>()
                .eq(ExpenseEntity::getUserId, uid)
                .in(ExpenseEntity::getTransactionId, "T004", "T004_A");
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var attempts = rows.stream()
                    .map(row -> executor.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        try {
                            return service.createExpensesWithTransactionCheck(uid, List.of(row));
                        } catch (ApiException conflict) {
                            assertTrue(conflict.getMessage().contains("T004_A"));
                            return false;
                        }
                    }))
                    .toList();
            assertNotEquals(
                    attempts.getFirst().get(20, TimeUnit.SECONDS),
                    attempts.getLast().get(20, TimeUnit.SECONDS));
            assertEquals(1L, expenses.selectCount(query));
        } finally {
            expenses.delete(query);
        }
    }

    private ExpenseCreateReq alipay(String transaction, int amount, int refund, String... ids) {
        var row = draftExpense();
        row.setTransactionId(transaction);
        row.setTransactionAmount(BigDecimal.valueOf(amount));
        row.setBookkeepingAmount(BigDecimal.valueOf(amount - refund));
        row.setRefundAmount(BigDecimal.valueOf(refund));
        row.setTransactionStatus(amount < 0 ? "退款成功" : "交易成功");
        if (ids.length > 0) {
            row.setAlipayRefundIds(List.of(ids));
        }
        return row;
    }

    private ExpenseCreateReq draftExpense() {
        var request = new ExpenseCreateReq();
        request.setBookkeepingAmount(new BigDecimal("42.50"));
        request.setExpenseTypeId(81L);
        request.setPayTypeId(1L);
        request.setExpenseDate(LocalDate.of(2026, 11, 12));
        request.setExpenseTime(LocalTime.NOON);
        request.setRemark("新增关联测试");
        return request;
    }

    @Test
    void 多笔支出绑定同一设备并支持更换及反复解绑重绑() {
        var first = expense(1L);
        var second = expense(1L);
        var device = device(1L);
        var replacement = device(1L);
        service.bind(1L, first.getId(), device.getId());
        service.bind(1L, second.getId(), device.getId());
        assertEquals(
                device.getId(), service.context(1L, first.getId()).getDevice().getId());
        assertEquals(
                device.getId(), service.context(1L, second.getId()).getDevice().getId());
        var relation = links.selectOne(
                new LambdaQueryWrapper<DeviceExpenseEntity>().eq(DeviceExpenseEntity::getExpenseId, first.getId()));
        for (int i = 0; i < 3; i++) {
            service.unbind(1L, first.getId());
            assertNull(service.context(1L, first.getId()).getDevice());
            service.bind(1L, first.getId(), replacement.getId());
        }
        assertEquals(
                relation.getId(),
                links.selectOne(new LambdaQueryWrapper<DeviceExpenseEntity>()
                                .eq(DeviceExpenseEntity::getExpenseId, first.getId()))
                        .getId());
        assertEquals(
                replacement.getId(),
                service.context(1L, first.getId()).getDevice().getId());
        assertEquals(
                new BigDecimal("100.00"),
                devices.selectById(replacement.getId()).getPurchasePrice());
        assertEquals(new BigDecimal("42.50"), expenses.selectById(first.getId()).getBookkeepingAmount());
    }

    @Test
    void 预填使用记账金额和业务日期并保留用户确认的修改() {
        var expense = expense(1L);
        var context = service.context(1L, expense.getId());
        assertEquals(new BigDecimal("42.50"), context.getDefaults().getPurchasePrice());
        assertEquals("2026-10-22", context.getDefaults().getPurchaseDate().toString());
        assertEquals("模拟耳机", context.getDefaults().getName());
        assertEquals("模拟商家", context.getDefaults().getPurchasePlace());
        assertEquals("模拟备注", context.getDefaults().getRemark());
        context.getDefaults().setName("修改后的名称");
        context.getDefaults().setPurchasePrice(new BigDecimal("50.00"));
        var device = service.createAndBind(1L, expense.getId(), context.getDefaults());
        assertEquals("修改后的名称", device.getName());
        assertEquals(new BigDecimal("50.00"), devices.selectById(device.getId()).getPurchasePrice());
        assertEquals(
                device.getId(), service.context(1L, expense.getId()).getDevice().getId());
    }

    @Test
    void 跨用户及已删除记录不可绑定() {
        var owned = expense(1L);
        var foreign = expense(2L);
        var ownedDevice = device(1L);
        var foreignDevice = device(2L);
        assertThrows(ResponseStatusException.class, () -> service.bind(1L, foreign.getId(), ownedDevice.getId()));
        assertThrows(ResponseStatusException.class, () -> service.bind(1L, owned.getId(), foreignDevice.getId()));
        assertThrows(ResponseStatusException.class, () -> service.context(1L, foreign.getId()));
        assertThrows(ResponseStatusException.class, () -> service.unbind(1L, foreign.getId()));
        service.deleteDevice(1L, ownedDevice.getId());
        assertThrows(ResponseStatusException.class, () -> service.bind(1L, owned.getId(), ownedDevice.getId()));
        assertNull(service.context(1L, owned.getId()).getDevice());
    }

    @Test
    void 重复新建拒绝且不生成多余设备() {
        var expense = expense(1L);
        var draft = service.context(1L, expense.getId()).getDefaults();
        service.createAndBind(1L, expense.getId(), draft);
        long count = devices.selectCount(null);
        assertThrows(ResponseStatusException.class, () -> service.createAndBind(1L, expense.getId(), draft));
        assertEquals(count, devices.selectCount(null));
    }

    @Test
    void 删除任一侧清理关联并保留另一侧及其他用户() {
        var first = expense(1L);
        var second = expense(1L);
        var foreign = expense(2L);
        var device = device(1L);
        var otherDevice = device(2L);
        service.bind(1L, first.getId(), device.getId());
        service.bind(1L, second.getId(), device.getId());
        service.bind(2L, foreign.getId(), otherDevice.getId());
        service.deleteExpenses(1L, List.of(first.getId(), foreign.getId()));
        assertNull(expenses.selectById(first.getId()));
        assertNotNull(expenses.selectById(foreign.getId()));
        assertNotNull(devices.selectById(device.getId()));
        assertTrue(links.findLinks(1L, List.of(first.getId())).isEmpty());
        service.deleteDevice(1L, device.getId());
        assertNotNull(expenses.selectById(second.getId()));
        assertNull(service.context(1L, second.getId()).getDevice());
        assertEquals(
                otherDevice.getId(),
                service.context(2L, foreign.getId()).getDevice().getId());
    }

    @Test
    void 账单列表只补全当前用户的设备关联() {
        var expense = expense(1L);
        var device = device(1L);
        service.bind(1L, expense.getId(), device.getId());
        var row = RecordApiConvertor.INSTANCE.toExpenseVO(expense);
        service.enrich(1L, List.of(row));
        assertEquals(device.getId(), row.getDeviceId());
        assertEquals("模拟设备", row.getDeviceName());

        var foreignRow = RecordApiConvertor.INSTANCE.toExpenseVO(expense);
        service.enrich(2L, List.of(foreignRow));
        assertNull(foreignRow.getDeviceName());
        assertNull(foreignRow.getDeviceId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 关联保存失败时新设备事务回滚() {
        var transaction = new TransactionTemplate(transactions);
        var expense = transaction.execute(status -> expense(1L));
        long before = devices.selectCount(null);
        try {
            doThrow(new IllegalStateException("模拟关联写入失败")).when(links).bind(any(DeviceExpenseEntity.class));
            var draft = new DeviceCreateReq();
            draft.setName("不应保留的设备");
            assertThrows(IllegalStateException.class, () -> service.createAndBind(1L, expense.getId(), draft));
            assertEquals(before, devices.selectCount(null));
            assertTrue(links.findLinks(1L, List.of(expense.getId())).isEmpty());
        } finally {
            transaction.executeWithoutResult(status -> expenses.deleteById(expense.getId()));
        }
    }

    private ExpenseEntity expense(long userId) {
        var row = new ExpenseEntity();
        row.setUserId(userId);
        row.setExpenseTypeId(81L);
        row.setPayTypeId(1L);
        row.setBookkeepingAmount(new BigDecimal("42.50"));
        row.setTransactionAmount(new BigDecimal("60.00"));
        row.setExpenseDate(LocalDate.of(2026, 10, 22));
        row.setExpenseTime(LocalTime.of(23, 30));
        row.setExpenseDesc("模拟耳机");
        row.setCounterparty("模拟商家");
        row.setRemark("模拟备注");
        row.setIsDeleted(0);
        expenses.insert(row);
        return row;
    }

    private DeviceEntity device(long userId) {
        var row = new DeviceEntity();
        row.setUserId(userId);
        row.setName("模拟设备");
        row.setPurchasePrice(new BigDecimal("100.00"));
        row.fillCreateCommonField(userId);
        devices.insert(row);
        return row;
    }
}
