package top.aiolife.statistics.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.statistics.pojo.req.StatisticQueryReq;
import top.aiolife.statistics.pojo.vo.StatisticOptionVO;
import top.aiolife.statistics.pojo.vo.StatisticResultVO;
import top.aiolife.statistics.pojo.vo.StatisticViewVO;
import top.aiolife.statistics.service.StatisticQueryService;

@Tag(name = "统计视图")
@RestController
@RequestMapping("/statistics")
@RequiredArgsConstructor
public class StatisticController {
    private final StatisticQueryService service;

    @GetMapping("/views")
    @Operation(summary = "查询可用统计视图")
    public ApiResponse<List<StatisticViewVO>> views(@CurrentUserId String userId) {
        return ApiResponse.success(service.list(IdCodec.decode(userId)));
    }

    @GetMapping("/views/{code}")
    @Operation(summary = "查询统计视图字段")
    public ApiResponse<StatisticViewVO> view(@CurrentUserId String userId, @PathVariable String code) {
        return ApiResponse.success(service.describe(IdCodec.decode(userId), code));
    }

    @GetMapping("/views/{code}/options")
    @Operation(summary = "查询统计视图分类选项")
    public ApiResponse<List<StatisticOptionVO>> options(@CurrentUserId String userId, @PathVariable String code,
                                                        @RequestParam String field) {
        return ApiResponse.success(service.options(IdCodec.decode(userId), code, field));
    }

    @PostMapping("/query")
    @Operation(summary = "计算视图统计值")
    public ApiResponse<StatisticResultVO> query(@CurrentUserId String userId, @Valid @RequestBody StatisticQueryReq query) {
        return ApiResponse.success(service.query(IdCodec.decode(userId), query));
    }
}
