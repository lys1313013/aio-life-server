package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.query.DailyStatusOptionQuery;
import top.aiolife.record.pojo.query.DailyStatusRangeQuery;
import top.aiolife.record.pojo.req.DailyStatusBatchReq;
import top.aiolife.record.pojo.req.DailyStatusCreateReq;
import top.aiolife.record.pojo.req.DailyStatusUpdateReq;
import top.aiolife.record.pojo.vo.DailyStatusBatchVO;
import top.aiolife.record.pojo.vo.DailyStatusOptionVO;
import top.aiolife.record.pojo.vo.DailyStatusRecordVO;
import top.aiolife.record.service.DailyStatusService;

@Tag(name = "每日状态")
@RestController
@RequestMapping("/daily-status-records")
@Validated
@RequiredArgsConstructor
public class DailyStatusRecordController {
    private final DailyStatusService service;

    @Operation(summary = "查询每日状态", description = "按本地日期升序，含起止日，最多 366 天。未记录的日期不返回。")
    @GetMapping
    public ApiResponse<List<DailyStatusRecordVO>> list(@CurrentUserId String userId,
                                                       @Valid @QueryParams DailyStatusRangeQuery query) {
        return ApiResponse.success(service.list(IdCodec.decode(userId), query.getStartDate(), query.getEndDate()));
    }

    @Operation(summary = "查询每日状态历史选项", description = "按最近使用时间倒序，默认每页 30 条。")
    @GetMapping("/options")
    public ApiResponse<PageResp<DailyStatusOptionVO>> options(@CurrentUserId String userId,
                                                              @Valid @QueryParams DailyStatusOptionQuery query) {
        return ApiResponse.success(service.options(IdCodec.decode(userId), query));
    }

    @Operation(summary = "新增每日状态", description = "同一天只允许一条记录。保存时更新对应文字的最近贴纸。")
    @PostMapping
    public ApiResponse<DailyStatusRecordVO> create(@CurrentUserId String userId,
                                                  @Valid @RequestBody DailyStatusCreateReq request) {
        return ApiResponse.success(service.create(IdCodec.decode(userId), request));
    }

    @Operation(summary = "修改每日状态", description = "日期固定，省略的字段保留，stickerKey 传 null 移除贴纸。")
    @PutMapping("/{id}")
    public ApiResponse<DailyStatusRecordVO> update(@CurrentUserId String userId, @PathVariable String id,
                                                  @Valid @RequestBody DailyStatusUpdateReq request) {
        return ApiResponse.success(service.update(IdCodec.decode(userId), IdCodec.decode(id), request));
    }

    @Operation(summary = "批量填写每日状态", description = "含起止日，最多 366 天。只填空白日，返回新增、跳过天数及范围内全部有效记录。")
    @PostMapping("/batch")
    public ApiResponse<DailyStatusBatchVO> batch(@CurrentUserId String userId,
                                                @Valid @RequestBody DailyStatusBatchReq request) {
        return ApiResponse.success(service.batch(IdCodec.decode(userId), request));
    }

    @Operation(summary = "删除每日状态", description = "只删除当天记录，保留历史选项。")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@CurrentUserId String userId, @PathVariable String id) {
        service.delete(IdCodec.decode(userId), IdCodec.decode(id));
        return ApiResponse.success();
    }
}
