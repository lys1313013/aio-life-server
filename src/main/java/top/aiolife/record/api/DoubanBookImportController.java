package top.aiolife.record.api;

import cn.dev33.satoken.annotation.SaCheckLogin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.req.DoubanBookImportReq;
import top.aiolife.record.pojo.vo.DoubanImportPreviewVO;
import top.aiolife.record.pojo.vo.DoubanImportResultVO;
import top.aiolife.record.service.DoubanBookImportService;

@Tag(name = "阅读 书籍 文章")
@RestController
@RequestMapping("/read-record/import/douban")
@RequiredArgsConstructor
@SaCheckLogin
public class DoubanBookImportController {
    private final DoubanBookImportService service;

    @Operation(summary = "预览豆瓣阅读记录导入")
    @PostMapping("/preview")
    public ApiResponse<DoubanImportPreviewVO> preview(
            @CurrentUserId Long userId, @RequestBody DoubanBookImportReq request) {
        return ApiResponse.success(service.preview(userId, request));
    }

    @Operation(summary = "导入豆瓣阅读记录")
    @PostMapping
    public ApiResponse<DoubanImportResultVO> importRecords(
            @CurrentUserId Long userId, @RequestBody DoubanBookImportReq request) {
        return ApiResponse.success(service.importRecords(userId, request));
    }
}
