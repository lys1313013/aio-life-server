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
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.req.DoubanMovieImportReq;
import top.aiolife.record.pojo.req.MovieCreateReq;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.vo.DoubanImportPreviewVO;
import top.aiolife.record.pojo.vo.DoubanImportResultVO;
import top.aiolife.record.pojo.vo.MovieParseVO;
import top.aiolife.record.pojo.vo.MovieVO;
import top.aiolife.record.service.IDoubanMovieImportService;
import top.aiolife.record.service.IMovieService;

/**
 * 影视记录控制器
 *
 * @author Trae
 * @date 2026/06/18
 */
@Tag(name = "观影 电影 电视剧")
@RestController
@RequestMapping("/movie")
@RequiredArgsConstructor
@SaCheckLogin
public class MovieController {

    private final IMovieService movieService;

    private final IDoubanMovieImportService doubanMovieImportService;

    @GetMapping("/page")
    @Operation(summary = "分页查询观影记录")
    public ApiResponse<PageResp<MovieVO>> pageList(@QueryParams MovieQuery query) {
        var page = movieService.pageList(query);
        return ApiResponse.success(PageResp.of(page.getRecords(), page.getTotal()));
    }

    @PostMapping
    @Operation(summary = "新增观影记录")
    public ApiResponse<Void> save(@Valid @RequestBody MovieCreateReq request) {
        MovieReq req = RecordApiConvertor.INSTANCE.fromMovieCreateReq(request);
        movieService.saveRecord(req);
        return ApiResponse.success();
    }

    @PutMapping
    @Operation(summary = "更新观影记录")
    public ApiResponse<Void> update(@Valid @RequestBody MovieReq req) {
        movieService.updateRecord(req);
        return ApiResponse.success();
    }

    @Operation(summary = "删除观影记录")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        movieService.deleteRecord(IdCodec.decode(id));
        return ApiResponse.success();
    }

    @Operation(summary = "查询观影记录详情")
    @GetMapping("/{id}")
    public ApiResponse<MovieVO> getById(@PathVariable String id) {
        return ApiResponse.success(movieService.getVOById(IdCodec.decode(id)));
    }

    @Operation(summary = "解析豆瓣影视信息")
    @GetMapping("/parse-douban")
    public ApiResponse<MovieParseVO> parseDouban(@RequestParam String url) {
        return ApiResponse.success(RecordApiConvertor.INSTANCE.toMovieParseVO(movieService.parseDouban(url)));
    }

    @Operation(summary = "预览豆瓣观影记录导入")
    @PostMapping("/import/douban/preview")
    public ApiResponse<DoubanImportPreviewVO> previewDoubanImport(@Valid @RequestBody DoubanMovieImportReq request) {
        return ApiResponse.success(doubanMovieImportService.preview(request));
    }

    @Operation(summary = "导入豆瓣观影记录")
    @PostMapping("/import/douban")
    public ApiResponse<DoubanImportResultVO> importDouban(@Valid @RequestBody DoubanMovieImportReq request) {
        return ApiResponse.success(doubanMovieImportService.importRecords(request));
    }

    @Operation(summary = "批量补全缺失的豆瓣观影封面", description = "返回本次新加入后台队列的记录数")
    @PostMapping("/covers/backfill")
    public ApiResponse<Integer> backfillCovers(@CurrentUserId Long userId) {
        return ApiResponse.success(doubanMovieImportService.enqueueMissingCovers(userId));
    }

    @Operation(summary = "查询待看及在看记录")
    @GetMapping("/active")
    public ApiResponse<List<MovieVO>> listActive() {
        return ApiResponse.success(movieService.listActive());
    }
}
