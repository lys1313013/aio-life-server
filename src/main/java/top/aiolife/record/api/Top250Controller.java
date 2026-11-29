package top.aiolife.record.api;

import cn.dev33.satoken.annotation.SaCheckLogin;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.vo.Top250ItemVO;
import top.aiolife.record.service.CreativeWorkService;

@RestController
@SaCheckLogin
@RequiredArgsConstructor
public class Top250Controller {
    private final CreativeWorkService works;

    @GetMapping("/movie/rankings/{id}/items")
    @Operation(summary = "豆瓣电影 Top250 和当前账号的看过状态、看完日期")
    public ApiResponse<List<Top250ItemVO>> movies(@PathVariable String id, @CurrentUserId Long userId) {
        return ApiResponse.success(works.top250("movie", IdCodec.decode(id), userId));
    }

    @GetMapping("/read-record/rankings/{id}/items")
    @Operation(summary = "豆瓣读书 Top250 和当前账号的读过状态、读完日期")
    public ApiResponse<List<Top250ItemVO>> books(@PathVariable String id, @CurrentUserId Long userId) {
        return ApiResponse.success(works.top250("book", IdCodec.decode(id), userId));
    }
}
