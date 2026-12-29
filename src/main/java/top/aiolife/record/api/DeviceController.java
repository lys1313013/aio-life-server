package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.vo.DeviceStatisticsVO;
import top.aiolife.record.pojo.query.DeviceFilterQuery;
import top.aiolife.record.pojo.query.DeviceQuery;
import top.aiolife.record.pojo.req.DeviceCreateReq;
import top.aiolife.record.pojo.req.DeviceUpdateReq;
import top.aiolife.record.pojo.vo.DeviceVO;
import top.aiolife.record.service.DeviceExpenseService;
import top.aiolife.record.service.IDeviceService;

/**
 * 设备控制器
 *
 * @author Lys
 * @date 2025/04/04 19:22
 */
@Tag(name = "设备")
@RestController
@AllArgsConstructor
@RequestMapping("/device")
public class DeviceController {

    private final IDeviceService deviceService;

    private final DeviceExpenseService deviceExpenseService;

    @Operation(summary = "分页查询设备")
    @GetMapping("/query")
    public ApiResponse<PageResp<DeviceVO>> query(@CurrentUserId String userId,
                                                 @QueryParams CommonQuery<DeviceQuery> requestQuery) {
        return ApiResponse.success(RecordApiConvertor.INSTANCE.toDeviceVOPage(deviceService.pageForUser(
                IdCodec.decode(userId), requestQuery.getCondition(),
                requestQuery.getPage(), requestQuery.getPageSize())));
    }

    @Operation(summary = "查询全部和各分类的设备统计")
    @GetMapping("/statistics")
    public ApiResponse<List<DeviceStatisticsVO>> statistics(@CurrentUserId String userId,
                                                            @QueryParams DeviceFilterQuery filter) {
        return ApiResponse.success(deviceService.statisticsForUser(IdCodec.decode(userId), filter));
    }

    @Operation(summary = "新增设备")
    @PostMapping
    public ApiResponse<Boolean> add(@CurrentUserId String userId,
                                    @Valid @RequestBody DeviceCreateReq entityReq) {
        DeviceEntity entity = RecordApiConvertor.INSTANCE.fromDeviceCreateReq(entityReq);
        return ApiResponse.success(deviceService.createForUser(IdCodec.decode(userId), entity));
    }

    @Operation(summary = "更新设备")
    @PutMapping("/{id}")
    public ApiResponse<Boolean> update(@CurrentUserId String userId, @PathVariable String id,
                                       @Valid @RequestBody DeviceUpdateReq entityReq) {
        if (!deviceService.updateForUser(IdCodec.decode(userId), IdCodec.decode(id), entityReq)) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "设备不存在或已删除");
        }
        return ApiResponse.success(true);
    }

    @Operation(summary = "删除设备")
    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(deviceExpenseService.deleteDevice(
                IdCodec.decode(userId), IdCodec.decode(id)));
    }

    @Operation(summary = "查询设备详情")
    @GetMapping("/{id}")
    public ApiResponse<DeviceVO> getDevice(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(RecordApiConvertor.INSTANCE.toDeviceVO(
                deviceService.getOwnedOrNull(IdCodec.decode(userId), IdCodec.decode(id))));
    }

    @Operation(summary = "调整设备顺序", description = "跨组移动时同步固定到首页或取消固定。无目标记录时按 isPinned 指定组，after 为 true 放组尾，否则放组首。返回本人全部有效记录的有序 ID。")
    @PutMapping("/order")
    public ApiResponse<List<String>> move(@CurrentUserId String userId, @Valid @RequestBody ItemMoveReq request) {
        return ApiResponse.success(deviceService.move(IdCodec.decode(userId), request));
    }
}
