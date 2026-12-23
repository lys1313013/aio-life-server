package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.req.ExpenseTagBatchReq;
import top.aiolife.record.pojo.vo.ExpenseTagChangeVO;
import top.aiolife.record.pojo.vo.ExpenseTagSummaryVO;
import top.aiolife.record.service.ExpenseTagService;
import top.aiolife.record.service.ExpenseTagUsage;
import top.aiolife.tag.pojo.req.UserTagCreateReq;
import top.aiolife.tag.pojo.req.UserTagOrderReq;
import top.aiolife.tag.pojo.req.UserTagUpdateReq;
import top.aiolife.tag.pojo.vo.UserTagVO;
import top.aiolife.tag.service.UserTagService;

/** 由支出路由限定业务及二级锁，不允许调用方切换到其他模块。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/expense/tags")
public class ExpenseTagController {
    private final UserTagService tags;
    private final ExpenseTagService expenses;

    @Operation(summary = "查询支出可用及停用标签")
    @GetMapping
    public ApiResponse<List<UserTagVO>> list(@CurrentUserId String userId) {
        return ApiResponse.success(tags.list(IdCodec.decode(userId), ExpenseTagUsage.BUSINESS));
    }

    @Operation(summary = "创建支出标签")
    @PostMapping
    public ApiResponse<UserTagVO> create(@CurrentUserId String userId, @Valid @RequestBody UserTagCreateReq request) {
        return ApiResponse.success(tags.create(IdCodec.decode(userId), ExpenseTagUsage.BUSINESS, request));
    }

    @Operation(summary = "修改支出标签")
    @PutMapping("/{id}")
    public ApiResponse<UserTagVO> update(@CurrentUserId String userId, @PathVariable String id,
                                         @Valid @RequestBody UserTagUpdateReq request) {
        return ApiResponse.success(tags.update(IdCodec.decode(userId), ExpenseTagUsage.BUSINESS, IdCodec.decode(id), request));
    }

    @Operation(summary = "删除未关联的支出标签")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> remove(@CurrentUserId String userId, @PathVariable String id) {
        tags.remove(IdCodec.decode(userId), ExpenseTagUsage.BUSINESS, IdCodec.decode(id));
        return ApiResponse.success();
    }

    @Operation(summary = "调整支出标签顺序", description = "提交全部支出标签 ID，包含停用项。")
    @PutMapping("/order")
    public ApiResponse<List<UserTagVO>> order(@CurrentUserId String userId, @Valid @RequestBody UserTagOrderReq request) {
        return ApiResponse.success(tags.reorder(IdCodec.decode(userId), ExpenseTagUsage.BUSINESS, request.getTagIds()));
    }

    @Operation(summary = "批量追加或移除支出标签", description = "ADD 追加，REMOVE 移除，单次最多 200 笔。")
    @PutMapping("/batch")
    public ApiResponse<List<ExpenseTagChangeVO>> batch(@CurrentUserId String userId,
                                                       @Valid @RequestBody ExpenseTagBatchReq request) {
        return ApiResponse.success(expenses.batch(IdCodec.decode(userId), request));
    }

    @Operation(summary = "按标签统计支出", description = "可选年份，省略统计全部历史。一笔支出可计入多个标签。")
    @GetMapping("/summary")
    public ApiResponse<List<ExpenseTagSummaryVO>> summary(@CurrentUserId String userId,
                                                          @RequestParam(required = false) Integer year) {
        return ApiResponse.success(expenses.summary(IdCodec.decode(userId), year));
    }
}
