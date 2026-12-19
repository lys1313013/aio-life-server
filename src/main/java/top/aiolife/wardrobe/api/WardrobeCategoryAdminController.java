package top.aiolife.wardrobe.api;

import cn.dev33.satoken.annotation.SaCheckRole;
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
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.wardrobe.convertor.WardrobeApiConvertor;
import top.aiolife.wardrobe.pojo.req.WardrobeCategorySaveReq;
import top.aiolife.wardrobe.pojo.vo.WardrobePresetVO;
import top.aiolife.wardrobe.service.IWardrobeCategoryService;

@Tag(name = "衣橱公共分类管理")
@RestController
@RequiredArgsConstructor
@RequestMapping("/system/wardrobe-categories")
@SaCheckRole("admin")
public class WardrobeCategoryAdminController {
    private final IWardrobeCategoryService service;

    @Operation(summary = "查询衣橱公共分类")
    @GetMapping
    public ApiResponse<List<WardrobePresetVO>> list() {
        return ApiResponse.success(service.listPresets());
    }

    @Operation(summary = "新增衣橱公共分类")
    @PostMapping
    public ApiResponse<WardrobePresetVO> create(@CurrentUserId String userId,
                                                @Valid @RequestBody WardrobeCategorySaveReq request) {
        return ApiResponse.success(service.savePreset(IdCodec.decode(userId), null,
                WardrobeApiConvertor.INSTANCE.fromWardrobeCategorySaveReq(request)));
    }

    @Operation(summary = "更新衣橱公共分类", description = "名称必填，其他字段省略保留。父分类或图标传 null 清空，排序传 0 重置。")
    @PutMapping("/{id}")
    public ApiResponse<WardrobePresetVO> update(@CurrentUserId String userId, @PathVariable String id,
                                                @Valid @RequestBody WardrobeCategorySaveReq request) {
        return ApiResponse.success(service.savePreset(IdCodec.decode(userId), IdCodec.decode(id),
                WardrobeApiConvertor.INSTANCE.fromWardrobeCategorySaveReq(request)));
    }

    @Operation(summary = "删除衣橱公共分类")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@CurrentUserId String userId, @PathVariable String id) {
        service.removePreset(IdCodec.decode(userId), IdCodec.decode(id));
        return ApiResponse.success();
    }
}
