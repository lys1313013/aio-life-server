package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.query.ExpenseQuery;
import top.aiolife.record.pojo.req.CommonReq;
import top.aiolife.record.pojo.req.ExpenseCreateReq;
import top.aiolife.record.pojo.req.ExpenseUpdateReq;
import top.aiolife.record.pojo.vo.ExpStaticByYearVO;
import top.aiolife.record.pojo.vo.ExpensePageVO;
import top.aiolife.record.service.DeviceExpenseService;
import top.aiolife.record.service.IExpenseService;

/**
 * 支出记录控制器
 *
 * @author Lys
 * @date 2025/10/03 21:01
 */
@Tag(name = "支出")
@RestController
@AllArgsConstructor
@RequestMapping("/expense")
public class ExpController {

    private final IExpenseService expenseService;

    private final DeviceExpenseService deviceExpenseService;

    @Operation(summary = "分页查询支出记录", description = "按支出日期筛选，同日未填时刻的记录排在最后。")
    @GetMapping("/query")
    public ApiResponse<ExpensePageVO> query(
            @CurrentUserId String userId, @QueryParams CommonQuery<ExpenseQuery> requestQuery) {
        long uid = IdCodec.decode(userId);
        ExpensePageVO result = expenseService.pageForUser(
                uid, requestQuery.getCondition(), requestQuery.getPage(), requestQuery.getPageSize());
        deviceExpenseService.enrich(uid, result.getItems());
        return ApiResponse.success(result);
    }

    @Operation(summary = "新增支出记录", description = "支出日期 expenseDate 必填，时刻 expenseTime（HH:mm:ss）选填。支付方式必须为本人可用项。")
    @PostMapping
    public ApiResponse<Boolean> insert(@CurrentUserId String userId, @Valid @RequestBody ExpenseCreateReq entityReq) {
        return ApiResponse.success(
                deviceExpenseService.createExpensesWithTransactionCheck(IdCodec.decode(userId), List.of(entityReq)));
    }

    @Operation(summary = "更新支出记录", description = "日期与时刻可独立修改，省略保留，expenseTime 传 null 清除时刻。支付方式不可清空或改选停用项。")
    @PutMapping
    public ApiResponse<Boolean> update(@CurrentUserId String userId, @Valid @RequestBody ExpenseUpdateReq entityReq) {
        if (!expenseService.updateForUser(IdCodec.decode(userId), entityReq)) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "支出记录不存在或已删除");
        }
        return ApiResponse.success(true);
    }

    @Operation(summary = "批量新增支出记录", description = "每笔必须提供支出日期及本人可用的支付方式，时刻选填，任一不合规则整批拒绝。")
    @PostMapping("/saveBatch")
    public ApiResponse<Boolean> saveBatch(
            @CurrentUserId String userId,
            @Valid @NotEmpty @RequestBody List<@NotNull @Valid ExpenseCreateReq> requests) {
        deviceExpenseService.createExpensesWithTransactionCheck(IdCodec.decode(userId), requests);
        return ApiResponse.success();
    }

    @Operation(summary = "删除支出记录")
    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(
                deviceExpenseService.deleteExpenses(IdCodec.decode(userId), List.of(IdCodec.decode(id))));
    }

    @Operation(summary = "批量删除支出记录")
    @PostMapping("/deleteBatch")
    public ApiResponse<Boolean> deleteBatch(@CurrentUserId String userId, @Valid @RequestBody CommonReq commonReq) {
        return ApiResponse.success(deviceExpenseService.deleteExpenses(
                IdCodec.decode(userId),
                commonReq.getIdList() == null ? List.<Long>of() : IdCodec.decodeAll(commonReq.getIdList())));
    }

    @Operation(summary = "按年度和分类统计支出", description = "统计当前用户全部历史，返回分类名称和金额。")
    @GetMapping("/statisticsByYear")
    public ApiResponse<List<ExpStaticByYearVO>> statisticsByYear(@CurrentUserId String userId) {
        return ApiResponse.success(expenseService.statisticsByYear(IdCodec.decode(userId)));
    }

    @Operation(summary = "按月份和分类统计支出", description = "统计当前用户全部历史，按年月分组，不接收日期筛选。")
    @GetMapping("/statisticsByMonth")
    public ApiResponse<List<ExpStaticByYearVO>> statisticsByMonth(@CurrentUserId String userId) {
        return ApiResponse.success(expenseService.statisticsByMonth(IdCodec.decode(userId)));
    }
}
