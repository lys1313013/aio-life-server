package top.aiolife.wardrobe.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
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
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.wardrobe.pojo.query.WardrobeOutfitQuery;
import top.aiolife.wardrobe.pojo.req.OutfitCreateReq;
import top.aiolife.wardrobe.pojo.req.OutfitUpdateReq;
import top.aiolife.wardrobe.pojo.vo.WardrobeOutfitPageVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeOutfitVO;
import top.aiolife.wardrobe.service.WardrobeOutfitService;

@RestController
@Tag(name = "衣橱搭配")
@RequestMapping("/wardrobe/outfits")
@RequiredArgsConstructor
public class WardrobeOutfitController {
    private final WardrobeOutfitService outfits;

    @Operation(
            summary = "分页查询搭配",
            description =
                    "默认按个人顺序，未编号的搭配按最近更新排在前面。itemId 反查包含指定衣物的搭配。重复 scene 参数匹配任一场景。第一页返回关键词、衣物和季节范围内使用的场景，不受场景选项限制。")
    @GetMapping
    public ApiResponse<WardrobeOutfitPageVO> list(
            @CurrentUserId String userId, @Valid @QueryParams WardrobeOutfitQuery query) {
        return ApiResponse.success(outfits.list(IdCodec.decode(userId), query));
    }

    @Operation(summary = "查询搭配详情")
    @GetMapping("/{id}")
    public ApiResponse<WardrobeOutfitVO> detail(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(outfits.detail(IdCodec.decode(userId), IdCodec.decode(id)));
    }

    @Operation(summary = "新增搭配", description = "至少一件本人衣物，按数组顺序保存两种排版。名称选填，留空返回 null。")
    @PostMapping
    public ApiResponse<WardrobeOutfitVO> create(
            @CurrentUserId String userId, @Valid @RequestBody OutfitCreateReq request) {
        return ApiResponse.success(outfits.create(IdCodec.decode(userId), request));
    }

    @Operation(summary = "调整搭配顺序", description = "须指定 targetId，不传 isPinned。仅调整列表位置，返回本人全部有效搭配的有序 ID。")
    @PutMapping("/order")
    public ApiResponse<List<String>> move(@CurrentUserId String userId, @Valid @RequestBody ItemMoveReq request) {
        return ApiResponse.success(outfits.move(IdCodec.decode(userId), request));
    }

    @Operation(
            summary = "更新搭配",
            description =
                    "version 必填。省略保留，name、scene、season、remark 可传 null 清空，scene 和 season 也可传空数组清空。items 传入时完整替换选品与两套排版，不允许空数组。")
    @PutMapping("/{id}")
    public ApiResponse<WardrobeOutfitVO> update(
            @CurrentUserId String userId, @PathVariable String id, @Valid @RequestBody OutfitUpdateReq request) {
        return ApiResponse.success(outfits.update(IdCodec.decode(userId), IdCodec.decode(id), request));
    }

    @Operation(summary = "删除搭配", description = "按当前版本移除搭配和明细，衣物与照片保留。")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(
            @CurrentUserId String userId, @PathVariable String id, @RequestParam("version") @Positive int version) {
        outfits.delete(IdCodec.decode(userId), IdCodec.decode(id), version);
        return ApiResponse.success();
    }
}
