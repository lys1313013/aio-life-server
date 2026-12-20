package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
import top.aiolife.record.pojo.req.AchievementSeenReq;
import top.aiolife.record.pojo.req.AchievementWearReq;
import top.aiolife.record.pojo.vo.AchievementOverviewVO;
import top.aiolife.record.pojo.vo.AchievementWearVO;
import top.aiolife.record.service.achievement.AchievementService;

/** 图鉴是固定目录与本人进度的聚合快照，未开放授予或自定义入口。 */
@Tag(name = "成就图鉴")
@RestController
@RequiredArgsConstructor
@RequestMapping("/achievements")
public class AchievementController {
    private final AchievementService service;

    @GetMapping
    @Operation(summary = "查询个人成就图鉴")
    public ApiResponse<AchievementOverviewVO> overview(@CurrentUserId String userId) {
        return ApiResponse.success(service.overview(IdCodec.decode(userId)));
    }

    @PostMapping("/refresh")
    @Operation(summary = "刷新个人成就进度", description = "返回最新快照，refreshing 为 true 时可稍后重新查询图鉴。")
    public ApiResponse<AchievementOverviewVO> refresh(@CurrentUserId String userId) {
        return ApiResponse.success(service.refresh(IdCodec.decode(userId)));
    }

    @PutMapping("/{id}/wear")
    @Operation(summary = "设置徽章佩戴状态", description = "id 为保留前导零的徽章编号。佩戴会替换当前选择，摘下只对指定徽章生效。")
    public ApiResponse<AchievementWearVO> wear(@CurrentUserId String userId, @PathVariable("id") String code,
                                               @Valid @RequestBody AchievementWearReq request) {
        return ApiResponse.success(service.wear(IdCodec.decode(userId), code, request.getWorn()));
    }

    @PostMapping("/seen")
    @Operation(summary = "标记新获成就为已读")
    public ApiResponse<Void> seen(@CurrentUserId String userId, @Valid @RequestBody AchievementSeenReq request) {
        service.markSeen(IdCodec.decode(userId), request.getCodes());
        return ApiResponse.success();
    }
}
