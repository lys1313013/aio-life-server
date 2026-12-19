package top.aiolife.database;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import top.aiolife.config.JsonConfig;
import tools.jackson.databind.exc.InvalidNullException;
import java.math.BigDecimal;
import java.time.LocalDate;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.record.api.DeviceController;
import top.aiolife.record.api.ExpController;
import top.aiolife.record.pojo.req.ExpenseUpdateReq;
import top.aiolife.record.pojo.req.IncomeUpdateReq;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.req.DeviceUpdateReq;
import top.aiolife.record.service.impl.DeviceServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.mapper.DeviceExpenseMapper;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.entity.DeviceExpenseEntity;
import top.aiolife.record.pojo.entity.ExpenseEntity;
import top.aiolife.record.pojo.req.DeviceCreateReq;
import top.aiolife.record.pojo.req.ExpenseCreateReq;
import top.aiolife.record.service.DeviceExpenseService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.VideoCoverStorage;
import top.aiolife.record.service.impl.ExpenseServiceImpl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;

/** 隔离 PostgreSQL 库中的关联行为，所有夹具由事务回滚。 */
@ActiveProfiles("test")
@SpringBootTest(classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import({DeviceExpenseService.class, ExpenseServiceImpl.class, RecordImageService.class, DeviceServiceImpl.class})
@Transactional
class DeviceExpenseIntegrationTest {
    @Autowired private DeviceExpenseService service;
    @Autowired private DeviceServiceImpl deviceService;
    @Autowired private ExpenseServiceImpl expenseService;
    @Autowired private IAttachmentMapper attachments;
    @Autowired private IDeviceMapper devices;
    @Autowired private IExpenseMapper expenses;
    @MockitoSpyBean private DeviceExpenseMapper links;
    @Autowired private PlatformTransactionManager transactions;
    @MockitoBean private UserDictDataService dictionaries;
    @MockitoBean private VideoCoverStorage storage;

    @Test void 新增支出同时关联已有设备或新建设备并保留普通录入() {
        var device = device(1L);
        var existing = draftExpense(); existing.setDeviceId(device.getId());
        var fresh = draftExpense();
        var newDevice = new DeviceCreateReq(); newDevice.setName("随支出新建的设备");
        newDevice.setPurchasePrice(new BigDecimal("42.50"));
        fresh.setNewDevice(newDevice);
        assertTrue(service.createExpenses(1L, List.of(existing, fresh, draftExpense())));
        var rows = expenses.selectList(new LambdaQueryWrapper<ExpenseEntity>()
                .eq(ExpenseEntity::getUserId, 1L).eq(ExpenseEntity::getRemark, "新增关联测试").orderByAsc(ExpenseEntity::getId));
        assertEquals(3, rows.size());
        assertEquals(device.getId(), service.context(1L, rows.get(0).getId()).getDevice().getId());
        assertEquals("随支出新建的设备", service.context(1L, rows.get(1).getId()).getDevice().getName());
        assertNull(service.context(1L, rows.get(2).getId()).getDevice());
        assertNull(rows.getFirst().getTransactionAmount());
        assertEquals(new BigDecimal("100.00"), devices.selectById(device.getId()).getPurchasePrice());
    }

    @Test void 局部编辑设备保留图片并按已有购买日期校验结束日期() throws Exception {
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
        assertEquals(attachment.getFileKey(), deviceService.getOwnedOrNull(1L, device.getId()).getFileId());
        var invalid = new DeviceUpdateReq();
        invalid.setEndDate(device.getPurchaseDate().minusDays(1));
        assertThrows(ApiException.class, () -> controller.update("1", id, invalid));
        controller.update("1", id, json.readValue("{\"fileId\":null}", DeviceUpdateReq.class));
        assertNull(deviceService.getOwnedOrNull(1L, device.getId()).getFileId());
    }

    @Test void 设备清空退役日时使用合并后的购买日期且不回填已清空的值() throws Exception {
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

    @Test void 支出显式清空支付方式和备注并保留省略的导入信息() throws Exception {
        var row = expense(1L);
        var update = JsonConfig.apiMapper().readValue("""
                {"payTypeId":null,"remark":null,"bookkeepingAmount":0}
                """, ExpenseUpdateReq.class);
        update.setId(row.getId());
        assertTrue(expenseService.updateForUser(1L, update));
        var saved = expenses.selectById(row.getId());
        assertNull(saved.getPayTypeId());
        assertNull(saved.getRemark());
        assertEquals(0, saved.getBookkeepingAmount().signum());
        assertEquals(row.getExpenseDesc(), saved.getExpenseDesc());
        assertEquals(row.getCounterparty(), saved.getCounterparty());
        assertEquals(row.getTransactionAmount(), saved.getTransactionAmount());
    }

    @Test void 局部更新非空字段允许省略但拒绝显式空值() {
        var json = JsonConfig.apiMapper();
        for (String field : List.of("name", "rating", "isPinned")) {
            assertThrows(InvalidNullException.class, () -> json.readValue("{\"" + field + "\":null}", DeviceUpdateReq.class));
        }
        for (String field : List.of("bookkeepingAmount", "expenseTypeId", "expenseTime")) {
            assertThrows(InvalidNullException.class, () -> json.readValue("{\"" + field + "\":null}", ExpenseUpdateReq.class));
        }
        for (String field : List.of("grossAmount", "incomeTypeId", "incomeDate")) {
            assertThrows(InvalidNullException.class, () -> json.readValue("{\"" + field + "\":null}", IncomeUpdateReq.class));
        }
    }

    @Test void 支出删除后保存备注或退款均返回业务失败() {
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

    @Test void 设备更新成功返回真且删除后再次保存返回业务失败() {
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

    @Test void 无描述和备注时提供空的设备名称供填写() {
        var request = draftExpense();
        request.setRemark(null);
        service.createExpenses(1L, List.of(request));
        var row = expenses.selectOne(new LambdaQueryWrapper<ExpenseEntity>().eq(ExpenseEntity::getUserId, 1L)
                .eq(ExpenseEntity::getExpenseTime, request.getExpenseTime()).isNull(ExpenseEntity::getRemark));
        assertEquals("", service.context(1L, row.getId()).getDefaults().getName());
    }

    @Test void 退款按累计金额保存且统计不二次扣减并支持清空() throws Exception {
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

    @Test void 部分更新交易金额不能小于已保存的退款() {
        var row = expense(1L);
        row.setRefundAmount(new BigDecimal("10"));
        expenses.updateById(row);
        var change = new ExpenseUpdateReq();
        change.setId(row.getId());
        change.setTransactionAmount(new BigDecimal("9.99"));
        assertThrows(ApiException.class, () -> expenseService.updateForUser(1L, change));
    }

    @Test void 批量支出拒绝超过两位小数的退款() {
        var request = draftExpense();
        request.setTransactionAmount(new BigDecimal("60"));
        request.setRefundAmount(new BigDecimal("1.001"));
        assertThrows(ApiException.class, () -> service.createExpenses(1L, List.of(draftExpense(), request)));
    }

    @Test void 支出原始交易金额区分未提交零值与清空() throws Exception {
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
        assertEquals(row.getBookkeepingAmount(), expenses.selectById(row.getId()).getBookkeepingAmount());
    }

    @Test void 同时提交已有设备与新设备时拒绝新增支出() {
        var existingDevice = device(1L);
        long expenseCount = expenses.selectCount(null);
        long deviceCount = devices.selectCount(null);
        var newDevice = new DeviceCreateReq();
        newDevice.setName("不应保存的新设备");
        var request = draftExpense();
        request.setDeviceId(existingDevice.getId());
        request.setNewDevice(newDevice);

        var error = assertThrows(ResponseStatusException.class,
                () -> service.createExpenses(1L, List.of(request)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals(expenseCount, expenses.selectCount(null));
        assertEquals(deviceCount, devices.selectCount(null));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 新增关联失败回滚整笔支出和新设备且不可关联其他用户设备() {
        long expenseCount = expenses.selectCount(null), deviceCount = devices.selectCount(null);
        var request = draftExpense(); request.setDeviceId(Long.MAX_VALUE);
        assertThrows(ResponseStatusException.class, () -> service.createExpenses(1L, List.of(request)));
        assertEquals(expenseCount, expenses.selectCount(null));
        var transaction = new TransactionTemplate(transactions);
        var foreign = transaction.execute(status -> device(2L));
        try {
            request.setDeviceId(foreign.getId());
            assertThrows(ResponseStatusException.class, () -> service.createExpenses(1L, List.of(request)));
            assertEquals(expenseCount, expenses.selectCount(null));
            request.setDeviceId(null);
            var draft = new DeviceCreateReq(); draft.setName("不应保存的设备"); request.setNewDevice(draft);
            doThrow(new IllegalStateException("模拟关联写入失败")).when(links).bind(any(DeviceExpenseEntity.class));
            assertThrows(IllegalStateException.class, () -> service.createExpenses(1L, List.of(request)));
            assertEquals(expenseCount, expenses.selectCount(null));
            assertEquals(deviceCount + 1, devices.selectCount(null));
        } finally { transaction.executeWithoutResult(status -> devices.deleteById(foreign.getId())); }
    }

    private ExpenseCreateReq draftExpense() {
        var request = new ExpenseCreateReq();
        request.setBookkeepingAmount(new BigDecimal("42.50")); request.setExpenseTypeId(81L); request.setPayTypeId(82L);
        request.setExpenseTime(LocalDateTime.of(2026, 11, 12, 12, 0)); request.setRemark("新增关联测试");
        return request;
    }

    @Test void 多笔支出绑定同一设备并支持更换及反复解绑重绑() {
        var first = expense(1L); var second = expense(1L);
        var device = device(1L); var replacement = device(1L);
        service.bind(1L, first.getId(), device.getId());
        service.bind(1L, second.getId(), device.getId());
        assertEquals(device.getId(), service.context(1L, first.getId()).getDevice().getId());
        assertEquals(device.getId(), service.context(1L, second.getId()).getDevice().getId());
        var relation = links.selectOne(new LambdaQueryWrapper<DeviceExpenseEntity>().eq(DeviceExpenseEntity::getExpenseId, first.getId()));
        for (int i = 0; i < 3; i++) {
            service.unbind(1L, first.getId());
            assertNull(service.context(1L, first.getId()).getDevice());
            service.bind(1L, first.getId(), replacement.getId());
        }
        assertEquals(relation.getId(), links.selectOne(new LambdaQueryWrapper<DeviceExpenseEntity>()
                .eq(DeviceExpenseEntity::getExpenseId, first.getId())).getId());
        assertEquals(replacement.getId(), service.context(1L, first.getId()).getDevice().getId());
        assertEquals(new BigDecimal("100.00"), devices.selectById(replacement.getId()).getPurchasePrice());
        assertEquals(new BigDecimal("42.50"), expenses.selectById(first.getId()).getBookkeepingAmount());
    }

    @Test void 预填使用记账金额和业务日期并保留用户确认的修改() {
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
        assertEquals(device.getId(), service.context(1L, expense.getId()).getDevice().getId());
    }

    @Test void 跨用户及已删除记录不可绑定() {
        var owned = expense(1L); var foreign = expense(2L);
        var ownedDevice = device(1L); var foreignDevice = device(2L);
        assertThrows(ResponseStatusException.class, () -> service.bind(1L, foreign.getId(), ownedDevice.getId()));
        assertThrows(ResponseStatusException.class, () -> service.bind(1L, owned.getId(), foreignDevice.getId()));
        assertThrows(ResponseStatusException.class, () -> service.context(1L, foreign.getId()));
        assertThrows(ResponseStatusException.class, () -> service.unbind(1L, foreign.getId()));
        service.deleteDevice(1L, ownedDevice.getId());
        assertThrows(ResponseStatusException.class, () -> service.bind(1L, owned.getId(), ownedDevice.getId()));
        assertNull(service.context(1L, owned.getId()).getDevice());
    }

    @Test void 重复新建拒绝且不生成多余设备() {
        var expense = expense(1L);
        var draft = service.context(1L, expense.getId()).getDefaults();
        service.createAndBind(1L, expense.getId(), draft);
        long count = devices.selectCount(null);
        assertThrows(ResponseStatusException.class, () -> service.createAndBind(1L, expense.getId(), draft));
        assertEquals(count, devices.selectCount(null));
    }

    @Test void 删除任一侧清理关联并保留另一侧及其他用户() {
        var first = expense(1L); var second = expense(1L); var foreign = expense(2L);
        var device = device(1L); var otherDevice = device(2L);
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
        assertEquals(otherDevice.getId(), service.context(2L, foreign.getId()).getDevice().getId());
    }

    @Test void 账单列表只补全当前用户的设备关联() {
        var expense = expense(1L); var device = device(1L);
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
            var draft = new DeviceCreateReq(); draft.setName("不应保留的设备");
            assertThrows(IllegalStateException.class, () -> service.createAndBind(1L, expense.getId(), draft));
            assertEquals(before, devices.selectCount(null));
            assertTrue(links.findLinks(1L, List.of(expense.getId())).isEmpty());
        } finally {
            transaction.executeWithoutResult(status -> expenses.deleteById(expense.getId()));
        }
    }

    private ExpenseEntity expense(long userId) {
        var row = new ExpenseEntity();
        row.setUserId(userId); row.setExpenseTypeId(81L); row.setPayTypeId(82L); row.setBookkeepingAmount(new BigDecimal("42.50")); row.setTransactionAmount(new BigDecimal("60.00"));
        row.setExpenseTime(LocalDateTime.of(2026, 10, 22, 23, 30)); row.setExpenseDesc("模拟耳机");
        row.setCounterparty("模拟商家"); row.setRemark("模拟备注"); row.setIsDeleted(0);
        expenses.insert(row); return row;
    }
    private DeviceEntity device(long userId) {
        var row = new DeviceEntity(); row.setUserId(userId); row.setName("模拟设备");
        row.setPurchasePrice(new BigDecimal("100.00")); row.fillCreateCommonField(userId);
        devices.insert(row); return row;
    }
}
