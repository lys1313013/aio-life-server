package top.aiolife.record.api;

import cn.dev33.satoken.annotation.SaCheckLogin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.pojo.query.ReadRecordQuery;
import top.aiolife.record.pojo.req.ReadRecordCreateReq;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.pojo.vo.ReadRecordParseVO;
import top.aiolife.record.pojo.vo.ReadRecordVO;
import top.aiolife.record.service.IReadRecordService;

@Tag(name = "阅读 书籍 文章")
@RestController
@RequestMapping("/read-record")
@RequiredArgsConstructor
@SaCheckLogin
public class ReadRecordController {

    private final IReadRecordService readRecordService;

    @GetMapping("/page")
    @Operation(summary = "分页查询阅读记录")
    public ApiResponse<PageResp<ReadRecordVO>> pageList(@QueryParams ReadRecordQuery query) {
        var page = readRecordService.pageList(query);
        return ApiResponse.success(PageResp.of(page.getRecords(), page.getTotal()));
    }

    @PostMapping
    @Operation(summary = "新增阅读记录", description = "返回字符串 ID；相同豆瓣条目返回已有记录 ID。")
    public ApiResponse<String> save(@Valid @RequestBody ReadRecordCreateReq request) {
        ReadRecordReq req = RecordApiConvertor.INSTANCE.fromReadRecordCreateReq(request);
        return ApiResponse.success(String.valueOf(readRecordService.saveRecord(req)));
    }

    @PutMapping
    @Operation(summary = "更新阅读记录")
    public ApiResponse<Void> update(@Valid @RequestBody ReadRecordReq req) {
        readRecordService.updateRecord(req);
        return ApiResponse.success();
    }

    @Operation(summary = "删除阅读记录")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        readRecordService.deleteRecord(IdCodec.decode(id));
        return ApiResponse.success();
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询阅读记录详情")
    public ApiResponse<ReadRecordVO> getById(@PathVariable String id) {
        return ApiResponse.success(readRecordService.getVOById(IdCodec.decode(id)));
    }

    @GetMapping("/parse-douban")
    @Operation(summary = "解析豆瓣书籍信息")
    public ApiResponse<ReadRecordParseVO> parseDouban(@RequestParam String url) {
        return ApiResponse.success(RecordApiConvertor.INSTANCE.toReadRecordParseVO(readRecordService.parseDouban(url)));
    }

    @GetMapping("/active")
    @Operation(summary = "查询想读及在读记录")
    public ApiResponse<List<ReadRecordVO>> listActive() {
        return ApiResponse.success(readRecordService.listActive());
    }
}
