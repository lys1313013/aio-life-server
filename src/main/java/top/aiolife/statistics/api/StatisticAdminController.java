package top.aiolife.statistics.api;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.exception.NotRoleException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.statistics.mapper.StatisticCatalog;
import top.aiolife.statistics.pojo.req.StatisticDefinitionReq;
import top.aiolife.statistics.pojo.req.StatisticDraftReq;
import top.aiolife.statistics.pojo.req.StatisticPreviewReq;
import top.aiolife.statistics.pojo.req.StatisticRevisionReq;
import top.aiolife.statistics.pojo.vo.StatisticAdminVO;
import top.aiolife.statistics.pojo.vo.StatisticResultVO;
import top.aiolife.statistics.pojo.vo.StatisticSourceVO;
import top.aiolife.statistics.service.StatisticQueryService;
import top.aiolife.statistics.service.StatisticViewService;

@Tag(name = "统计视图管理")
@RestController
@RequestMapping("/statistics/admin")
@SaCheckRole("admin")
@RequiredArgsConstructor
public class StatisticAdminController {
    private final StatisticViewService views;
    private final StatisticQueryService queries;

    @GetMapping("/sources")
    @Operation(summary = "查询可配置的主表与关联")
    public ApiResponse<List<StatisticSourceVO>> sources() {
        return ApiResponse.success(StatisticCatalog.describe());
    }

    @GetMapping("/views")
    @Operation(summary = "查询统计视图草稿及发布状态")
    public ApiResponse<List<StatisticAdminVO>> list() {
        return ApiResponse.success(views.list());
    }

    @PostMapping("/views")
    @Operation(summary = "创建统计视图草稿")
    public ApiResponse<StatisticAdminVO> create(@CurrentUserId String userId,
                                                @Valid @RequestBody StatisticDefinitionReq request) {
        return ApiResponse.success(views.create(IdCodec.decode(userId), request));
    }

    @PutMapping("/views/{id}")
    @Operation(summary = "替换统计视图草稿")
    public ApiResponse<StatisticAdminVO> update(@CurrentUserId String userId, @PathVariable String id,
                                                @Valid @RequestBody StatisticDraftReq request) {
        return ApiResponse.success(views.save(IdCodec.decode(userId), IdCodec.decode(id), request.revision(), request.definition()));
    }

    @PostMapping("/preview")
    @Operation(summary = "按本人数据预览统计视图")
    public ApiResponse<StatisticResultVO> preview(@CurrentUserId String userId, @Valid @RequestBody StatisticPreviewReq request) {
        return ApiResponse.success(queries.preview(IdCodec.decode(userId), request.definition(), request.query()));
    }

    @PostMapping("/views/{id}/publish")
    @Operation(summary = "发布统计视图")
    public ApiResponse<StatisticAdminVO> publish(@CurrentUserId String userId, @PathVariable String id,
                                                 @Valid @RequestBody StatisticRevisionReq request) {
        return ApiResponse.success(views.enable(IdCodec.decode(userId), IdCodec.decode(id), request.revision(), true));
    }

    @PostMapping("/views/{id}/disable")
    @Operation(summary = "下架统计视图")
    public ApiResponse<StatisticAdminVO> disable(@CurrentUserId String userId, @PathVariable String id,
                                                 @Valid @RequestBody StatisticRevisionReq request) {
        return ApiResponse.success(views.enable(IdCodec.decode(userId), IdCodec.decode(id), request.revision(), false));
    }

    @ExceptionHandler(NotRoleException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ApiResponse<Void> forbidden() {
        return ApiResponse.error(HttpStatus.FORBIDDEN.value(), "仅管理员可配置统计视图");
    }
}
