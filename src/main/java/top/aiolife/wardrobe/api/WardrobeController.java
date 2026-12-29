package top.aiolife.wardrobe.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.wardrobe.convertor.WardrobeApiConvertor;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;
import top.aiolife.wardrobe.pojo.req.CategoryReq;
import top.aiolife.wardrobe.pojo.req.WardrobeCategorySaveReq;
import top.aiolife.wardrobe.pojo.req.WardrobeItemReq;
import top.aiolife.wardrobe.pojo.req.WardrobeItemSaveReq;
import top.aiolife.wardrobe.pojo.vo.CategoryVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemPageVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeStatsVO;
import top.aiolife.wardrobe.service.IWardrobeCategoryService;
import top.aiolife.wardrobe.service.IWardrobeItemService;

/**
 * 衣橱控制器。
 *
 * @author Lys
 * @date 2026/11/13
 */
@Slf4j
@Tag(name = "衣橱")
@RestController
@RequestMapping("/wardrobe")
@RequiredArgsConstructor
public class WardrobeController {

    private final IWardrobeItemService wardrobeItemService;
    private final IWardrobeCategoryService wardrobeCategoryService;

    @Operation(summary = "分页查询衣物列表", description = "多季取并集，件数和总价统计所有匹配衣物，各季件数只应用关键词和分类。第一页另返回不受筛选限制的已用分类 ID。")
    @GetMapping("/items")
    public ApiResponse<WardrobeItemPageVO> listItems(@CurrentUserId String userId,
                                                      @Valid @QueryParams WardrobeItemQuery query) {
        return ApiResponse.success(wardrobeItemService.listItems(IdCodec.decode(userId), query));
    }

    @Operation(summary = "查询衣物详情")
    @GetMapping("/items/{id}")
    public ApiResponse<WardrobeItemVO> getItem(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(wardrobeItemService.getItem(
                IdCodec.decode(id), IdCodec.decode(userId)));
    }

    @Operation(summary = "新增衣物")
    @PostMapping("/items")
    public ApiResponse<Void> saveItem(@CurrentUserId String userId,
                                      @Valid @RequestBody WardrobeItemSaveReq request) {
        WardrobeItemReq req = WardrobeApiConvertor.INSTANCE.fromWardrobeItemSaveReq(request);
        wardrobeItemService.saveItem(IdCodec.decode(userId), req);
        return ApiResponse.success();
    }

    @Operation(summary = "更新衣物", description = "省略字段保留，显式 null 清空可选字段，季节传 [] 也可清空。名称、状态、固定和喜爱度不可传 null。")
    @PutMapping("/items/{id}")
    public ApiResponse<Void> updateItem(@CurrentUserId String userId, @PathVariable String id,
                                        @Valid @RequestBody WardrobeItemSaveReq request) {
        WardrobeItemReq req = WardrobeApiConvertor.INSTANCE.fromWardrobeItemSaveReq(request);
        req.setId(IdCodec.decode(id));
        wardrobeItemService.updateItem(IdCodec.decode(userId), req);
        return ApiResponse.success();
    }

    @Operation(summary = "删除未保存的衣物照片", description = "仅作废当前用户尚未绑定的衣物附件，已绑定或重复删除不产生变更。")
    @DeleteMapping("/draft-photos/{fileId}")
    public ApiResponse<Void> discardPhoto(@CurrentUserId String userId, @PathVariable String fileId) {
        wardrobeItemService.discardPhoto(IdCodec.decode(userId), fileId);
        return ApiResponse.success();
    }

    @Operation(summary = "删除衣物")
    @DeleteMapping("/items/{id}")
    public ApiResponse<Void> deleteItem(@CurrentUserId String userId, @PathVariable String id) {
        wardrobeItemService.removeItem(IdCodec.decode(id), IdCodec.decode(userId));
        return ApiResponse.success();
    }

    @Operation(summary = "查询衣橱统计")
    @GetMapping("/stats")
    public ApiResponse<WardrobeStatsVO> getStats(@CurrentUserId String userId) {
        return ApiResponse.success(wardrobeItemService.getStats(IdCodec.decode(userId)));
    }

    @Operation(summary = "查询衣物分类")
    @GetMapping("/categories")
    public ApiResponse<List<CategoryVO>> listCategories(@CurrentUserId String userId) {
        return ApiResponse.success(wardrobeCategoryService.listCategories(IdCodec.decode(userId)));
    }

    @Operation(summary = "新增衣物分类")
    @PostMapping("/categories")
    public ApiResponse<Void> saveCategory(@CurrentUserId String userId,
                                          @Valid @RequestBody WardrobeCategorySaveReq request) {
        CategoryReq req = WardrobeApiConvertor.INSTANCE.fromWardrobeCategorySaveReq(request);
        wardrobeCategoryService.saveCategory(IdCodec.decode(userId), req);
        return ApiResponse.success();
    }

    @Operation(summary = "更新衣物分类", description = "名称必填，其他字段省略保留。父分类或图标传 null 清空，排序传 0 重置。")
    @PutMapping("/categories/{id}")
    public ApiResponse<Void> updateCategory(@CurrentUserId String userId, @PathVariable String id,
                                            @Valid @RequestBody WardrobeCategorySaveReq request) {
        CategoryReq req = WardrobeApiConvertor.INSTANCE.fromWardrobeCategorySaveReq(request);
        req.setId(IdCodec.decode(id));
        wardrobeCategoryService.updateCategory(IdCodec.decode(userId), req);
        return ApiResponse.success();
    }

    @Operation(summary = "删除衣物分类")
    @DeleteMapping("/categories/{id}")
    public ApiResponse<Void> deleteCategory(@CurrentUserId String userId, @PathVariable String id) {
        wardrobeCategoryService.removeCategory(IdCodec.decode(id), IdCodec.decode(userId));
        return ApiResponse.success();
    }

    @Operation(summary = "调整衣物顺序", description = "跨组移动时同步固定到首页或取消固定。无目标记录时按 isPinned 指定组，after 为 true 放组尾，否则放组首。返回本人全部有效记录的有序 ID。")
    @PutMapping("/items/order")
    public ApiResponse<List<String>> move(@CurrentUserId String userId, @Valid @RequestBody ItemMoveReq request) {
        return ApiResponse.success(wardrobeItemService.move(IdCodec.decode(userId), request));
    }
}
