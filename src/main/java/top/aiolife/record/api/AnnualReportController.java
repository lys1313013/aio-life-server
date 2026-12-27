package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.vo.AnnualReportVO;
import top.aiolife.record.service.annual.AnnualReportService;

@Tag(name = "年度报告")
@RestController
@RequiredArgsConstructor
@RequestMapping("/profile/annual-report")
public class AnnualReportController {
    private final AnnualReportService reports;

    @GetMapping
    @Operation(summary = "查看个人年度报告", description = "按北京时间自然年汇总本人可访问的记录。year 省略取当年，支持 1900 年至当年。")
    public ApiResponse<AnnualReportVO> get(@CurrentUserId String userId, @RequestParam(required = false) Integer year,
                                           HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return ApiResponse.success(reports.get(IdCodec.decode(userId), year));
    }
}
