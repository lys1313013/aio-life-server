package top.aiolife.household.api;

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
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.household.pojo.query.HouseholdQuery;
import top.aiolife.household.pojo.req.HouseholdCreateReq;
import top.aiolife.household.pojo.req.HouseholdItemReq;
import top.aiolife.household.pojo.vo.HouseholdItemVO;
import top.aiolife.household.service.HouseholdService;

@RestController
@RequestMapping("/household/items")
@RequiredArgsConstructor
public class HouseholdController {
    private final HouseholdService service;

    @GetMapping
    @Operation(summary = "分页查询生活用品")
    public ApiResponse<PageResp<HouseholdItemVO>> page(
            @CurrentUserId String user, @QueryParams CommonQuery<HouseholdQuery> query) {
        return ApiResponse.success(service.page(IdCodec.decode(user), query));
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询一件生活用品")
    public ApiResponse<HouseholdItemVO> detail(@CurrentUserId String user, @PathVariable("id") String id) {
        return ApiResponse.success(service.detail(IdCodec.decode(user), IdCodec.decode(id)));
    }

    @PostMapping
    @Operation(summary = "新增生活用品")
    public ApiResponse<List<HouseholdItemVO>> create(
            @CurrentUserId String user, @Valid @RequestBody HouseholdCreateReq form) {
        return ApiResponse.success(service.create(IdCodec.decode(user), form));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新生活用品", description = "完整表单替换，名称和状态必填。省略或传 null 的可选字段（含图片）会清空。")
    public ApiResponse<HouseholdItemVO> update(
            @CurrentUserId String user, @PathVariable("id") String id, @Valid @RequestBody HouseholdItemReq form) {
        return ApiResponse.success(service.update(IdCodec.decode(user), IdCodec.decode(id), form));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除生活用品")
    public ApiResponse<Boolean> remove(@CurrentUserId String user, @PathVariable("id") String id) {
        service.remove(IdCodec.decode(user), IdCodec.decode(id));
        return ApiResponse.success(true);
    }

    @Operation(summary = "调整生活用品顺序", description = "须指定 targetId，不传 isPinned。返回本人全部有效记录的有序 ID。")
    @PutMapping("/order")
    public ApiResponse<List<String>> move(@CurrentUserId String userId, @Valid @RequestBody ItemMoveReq request) {
        return ApiResponse.success(service.move(IdCodec.decode(userId), request));
    }
}
