package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.util.SysUtil;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.enums.LedgerSort;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.record.pojo.entity.ExpenseEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.query.ExpenseQuery;
import top.aiolife.record.pojo.req.ExpenseUpdateReq;
import top.aiolife.record.pojo.vo.ExpStaByYearVO;
import top.aiolife.record.pojo.vo.ExpStaticByYearVO;
import top.aiolife.record.pojo.vo.ExpensePageVO;
import top.aiolife.record.service.ExpenseRefund;
import top.aiolife.record.service.ExpenseTagService;
import top.aiolife.record.service.IExpenseService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.tag.service.UserTagService;

/**
 * 支出服务实现
 *
 * @author Lys
 * @date 2025/10/05 21:42
 */
@Service
@RequiredArgsConstructor
public class ExpenseServiceImpl extends ServiceImpl<IExpenseMapper, ExpenseEntity> implements IExpenseService {

    private final UserDictDataService userDictDataService;
    private final ExpenseTagService expenseTags;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ExpensePageVO pageForUser(long userId, ExpenseQuery condition, int page, int pageSize) {
        LambdaQueryWrapper<ExpenseEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExpenseEntity::getUserId, userId);
        if (condition != null) {
            var ids = UserTagService.ids(condition.getTagIds());
            var mode = condition.getTagMatchMode();
            if (!ids.isEmpty() || mode != null) {
                if (mode == null) {
                    mode = "ANY";
                }
                boolean presence = "TAGGED".equals(mode) || "UNTAGGED".equals(mode);
                if (presence != ids.isEmpty()
                        || !List.of("ANY", "ALL", "EXCLUDE", "TAGGED", "UNTAGGED")
                                .contains(mode)) {
                    throw new ApiException(ResponseCodeConst.PARAM_FAIL, "标签筛选方式与标签集合不匹配");
                }
                if (!presence) {
                    expenseTags.validateFilter(userId, ids);
                }
                IExpenseMapper.filterTags(
                        wrapper, userId, ids.stream().map(Object::toString).toList(), mode);
            }
            if (SysUtil.isNotEmpty(condition.getExpenseTypeId())) {
                wrapper.eq(ExpenseEntity::getExpenseTypeId, IdCodec.decode(condition.getExpenseTypeId()));
            }
            if (SysUtil.isNotEmpty(condition.getPayTypeId())) {
                wrapper.eq(ExpenseEntity::getPayTypeId, IdCodec.decode(condition.getPayTypeId()));
            }
            if (SysUtil.isNotEmpty(condition.getYear())) {
                LocalDate start = LocalDate.parse(condition.getYear() + "-01-01");
                wrapper.ge(ExpenseEntity::getExpenseDate, start).lt(ExpenseEntity::getExpenseDate, start.plusYears(1));
            }
            filterPeriod(wrapper, condition);
            IlikeQuery.anyOf(
                    wrapper,
                    SysUtil.isNotEmpty(condition.getRemark()),
                    condition.getRemark(),
                    ExpenseEntity::getRemark);
            IlikeQuery.anyOf(
                    wrapper,
                    SysUtil.isNotEmpty(condition.getCounterparty()),
                    condition.getCounterparty(),
                    ExpenseEntity::getCounterparty);
            IlikeQuery.anyOf(
                    wrapper,
                    SysUtil.isNotEmpty(condition.getExpenseDesc()),
                    condition.getExpenseDesc(),
                    ExpenseEntity::getExpenseDesc);
        }
        ExpensePageVO result = baseMapper.summarize(wrapper);
        LedgerSort sort = condition == null ? null : condition.getSort();
        if (sort != null && sort != LedgerSort.DATE_ASC && sort != LedgerSort.DATE_DESC) {
            SFunction<ExpenseEntity, ?> column = switch (sort) {
                case AMOUNT_ASC, AMOUNT_DESC -> ExpenseEntity::getBookkeepingAmount;
                case TRANSACTION_AMOUNT_ASC, TRANSACTION_AMOUNT_DESC -> ExpenseEntity::getTransactionAmount;
                case TYPE_ASC, TYPE_DESC -> ExpenseEntity::getExpenseTypeId;
                case PAY_TYPE_ASC, PAY_TYPE_DESC -> ExpenseEntity::getPayTypeId;
                case REMARK_ASC, REMARK_DESC -> ExpenseEntity::getRemark;
                case DESCRIPTION_ASC, DESCRIPTION_DESC -> ExpenseEntity::getExpenseDesc;
                case COUNTERPARTY_ASC, COUNTERPARTY_DESC -> ExpenseEntity::getCounterparty;
                case TRANSACTION_ID_ASC, TRANSACTION_ID_DESC -> ExpenseEntity::getTransactionId;
                case TRANSACTION_STATUS_ASC, TRANSACTION_STATUS_DESC -> ExpenseEntity::getTransactionStatus;
                case MERCHANT_ORDER_ASC, MERCHANT_ORDER_DESC -> ExpenseEntity::getMerchantOrderNo;
                default -> throw new IllegalArgumentException("不支持的排序字段");
            };
            wrapper.orderBy(true, sort.ascending(), column);
        }
        boolean ascending = sort == LedgerSort.DATE_ASC;
        wrapper.orderBy(true, ascending, ExpenseEntity::getExpenseDate);
        if (ascending) {
            QueryOrder.ascNullsLast(wrapper, ExpenseEntity::getExpenseTime);
        } else {
            QueryOrder.descNullsLast(wrapper, ExpenseEntity::getExpenseTime);
        }
        wrapper.orderByDesc(ExpenseEntity::getId);
        Page<ExpenseEntity> details = baseMapper.selectPage(new Page<>(page, pageSize, false), wrapper);
        result.setItems(RecordApiConvertor.INSTANCE.toExpenseVOList(details.getRecords()));
        expenseTags.enrich(userId, details.getRecords(), result.getItems());
        return result;
    }

    /** 整日范围纳入仅有日期的账目。只覆盖某天部分时段时，该日必须有能确认落入范围的时刻。 */
    private static void filterPeriod(LambdaQueryWrapper<ExpenseEntity> wrapper, ExpenseQuery condition) {
        var start = condition.getStartTime();
        if (start != null) {
            var date = start.toLocalDate();
            wrapper.ge(ExpenseEntity::getExpenseDate, date);
            if (!start.toLocalTime().equals(LocalTime.MIDNIGHT)) {
                wrapper.and(day -> day.gt(ExpenseEntity::getExpenseDate, date)
                        .or()
                        .ge(ExpenseEntity::getExpenseTime, start.toLocalTime()));
            }
        }
        var end = condition.getEndTime();
        if (end != null) {
            var date = end.toLocalDate();
            wrapper.le(ExpenseEntity::getExpenseDate, date);
            if (end.toLocalTime().isBefore(LocalTime.of(23, 59, 59))) {
                wrapper.and(day -> day.lt(ExpenseEntity::getExpenseDate, date)
                        .or()
                        .le(ExpenseEntity::getExpenseTime, end.toLocalTime()));
            }
        }
        var before = condition.getEndTimeBefore();
        if (before != null) {
            var date = before.toLocalDate();
            if (before.toLocalTime().equals(LocalTime.MIDNIGHT)) {
                wrapper.lt(ExpenseEntity::getExpenseDate, date);
            } else {
                wrapper.le(ExpenseEntity::getExpenseDate, date)
                        .and(day -> day.lt(ExpenseEntity::getExpenseDate, date)
                                .or()
                                .lt(ExpenseEntity::getExpenseTime, before.toLocalTime()));
            }
        }
    }

    @Override
    @Transactional
    public boolean updateForUser(long userId, ExpenseUpdateReq request) {
        var entity = RecordApiConvertor.INSTANCE.fromExpenseUpdateReq(request);
        boolean checkAmount = request.hasField("transactionAmount") || request.hasField("refundAmount");
        var current = request.hasField("tagIds") ? expenseTags.prepareUpdate(userId, entity) : null;
        if (checkAmount || request.hasField("payTypeId")) {
            if (current == null) {
                current = baseMapper.lockOwned(userId, request.getId());
            }
            if (current == null) {
                return false;
            }
        }
        if (request.hasField("payTypeId")) {
            Long payment = request.getPayTypeId();
            if (payment == null) {
                throw new ApiException(ResponseCodeConst.PARAM_FAIL, "支付方式不能为空");
            }
            if (payment.equals(current.getPayTypeId())) {
                // 保留原支付方式，即使它已停用。禁止改选停用项。
                entity.setPayTypeId(null);
            } else {
                userDictDataService.requireExpensePayments(userId, List.of(payment));
            }
        }
        if (checkAmount) {
            ExpenseRefund.validate(
                    request.hasField("transactionAmount")
                            ? request.getTransactionAmount()
                            : current.getTransactionAmount(),
                    request.hasField("refundAmount") ? request.getRefundAmount() : current.getRefundAmount());
        }
        entity.setUserId(userId);
        entity.setUpdateUser(userId);
        entity.setUpdateTime(LocalDateTime.now());
        if (entity.getTransactionId() != null && !entity.getTransactionId().isBlank()) {
            var duplicate = new LambdaQueryWrapper<ExpenseEntity>()
                    .eq(ExpenseEntity::getUserId, userId)
                    .eq(ExpenseEntity::getTransactionId, entity.getTransactionId())
                    .ne(ExpenseEntity::getId, entity.getId());
            if (baseMapper.selectCount(duplicate) > 0) {
                throw new ApiException(ResponseCodeConst.COMMON_FAIL, "交易号已存在: " + entity.getTransactionId());
            }
        }
        LambdaUpdateWrapper<ExpenseEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.set(
                request.hasField("expenseTime") && entity.getExpenseTime() == null,
                ExpenseEntity::getExpenseTime,
                null);
        wrapper.set(
                request.hasField("transactionAmount") && entity.getTransactionAmount() == null,
                ExpenseEntity::getTransactionAmount,
                null);
        wrapper.set(
                request.hasField("refundAmount") && entity.getRefundAmount() == null,
                ExpenseEntity::getRefundAmount,
                null);
        wrapper.set(
                request.hasField("counterparty") && entity.getCounterparty() == null,
                ExpenseEntity::getCounterparty,
                null);
        wrapper.set(
                request.hasField("counterpartyAcct") && entity.getCounterpartyAcct() == null,
                ExpenseEntity::getCounterpartyAcct,
                null);
        wrapper.set(request.hasField("remark") && entity.getRemark() == null, ExpenseEntity::getRemark, null);
        wrapper.set(
                request.hasField("transactionId") && entity.getTransactionId() == null,
                ExpenseEntity::getTransactionId,
                null);
        wrapper.set(
                request.hasField("expenseDesc") && entity.getExpenseDesc() == null,
                ExpenseEntity::getExpenseDesc,
                null);
        wrapper.set(
                request.hasField("merchantOrderNo") && entity.getMerchantOrderNo() == null,
                ExpenseEntity::getMerchantOrderNo,
                null);
        wrapper.set(
                request.hasField("transactionStatus") && entity.getTransactionStatus() == null,
                ExpenseEntity::getTransactionStatus,
                null);
        wrapper.eq(ExpenseEntity::getId, entity.getId());
        wrapper.eq(ExpenseEntity::getUserId, userId);
        return baseMapper.update(entity, wrapper) > 0;
    }

    @Override
    public List<ExpStaticByYearVO> statisticsByYear(long userId) {
        List<ExpStaByYearVO> list = baseMapper.statisticsByYear(userId);
        Map<Long, String> dictMap = expenseTypeNames(userId);
        Map<Integer, List<ExpStaByYearVO>> grouped =
                list.stream().collect(Collectors.groupingBy(ExpStaByYearVO::getYear));
        List<ExpStaticByYearVO> result = new ArrayList<>();
        for (Map.Entry<Integer, List<ExpStaByYearVO>> entry : grouped.entrySet()) {
            ExpStaticByYearVO year = new ExpStaticByYearVO();
            year.setYear(entry.getKey());
            List<ExpStaByYearVO> detail = entry.getValue();
            detail.forEach(item -> item.setTypeName(dictMap.getOrDefault(item.getTypeId(), "未命名分类")));
            year.setDetail(detail);
            result.add(year);
        }
        return result;
    }

    @Override
    public List<ExpStaticByYearVO> statisticsByMonth(long userId) {
        List<ExpStaByYearVO> list = baseMapper.statisticsByMonth(userId);
        Map<Long, String> dictMap = expenseTypeNames(userId);
        Map<String, List<ExpStaByYearVO>> grouped = list.stream()
                .collect(Collectors.groupingBy(item -> item.getYear() + "-" + String.format("%02d", item.getMonth())));
        List<ExpStaticByYearVO> result = new ArrayList<>();
        for (Map.Entry<String, List<ExpStaByYearVO>> entry : grouped.entrySet()) {
            ExpStaticByYearVO month = new ExpStaticByYearVO();
            String[] yearMonth = entry.getKey().split("-");
            month.setYear(Integer.parseInt(yearMonth[0]));
            month.setMonth(Integer.parseInt(yearMonth[1]));
            List<ExpStaByYearVO> detail = entry.getValue();
            detail.forEach(item -> item.setTypeName(dictMap.getOrDefault(item.getTypeId(), "未命名分类")));
            month.setDetail(detail);
            result.add(month);
        }
        return result;
    }

    private Map<Long, String> expenseTypeNames(long userId) {
        List<UserDictDataEntity> dictDataList =
                userDictDataService.listUserVisibleDictData(userId, DictTypeEnum.EXP_TYPE.getValue());
        return dictDataList.stream()
                .filter(row -> row.getDictLabel() != null && !row.getDictLabel().isBlank())
                .collect(Collectors.toMap(UserDictDataEntity::getId, UserDictDataEntity::getDictLabel));
    }
}
