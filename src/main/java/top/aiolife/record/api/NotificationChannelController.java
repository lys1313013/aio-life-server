package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.notification.NotificationPreferenceService;
import top.aiolife.record.pojo.req.NotificationPreferenceUpdateReq;
import top.aiolife.record.pojo.vo.NotificationPreferenceVO;

import java.util.List;

/**
 * 通知渠道控制器。
 *
 * @author Lys
 */
@Tag(name = "通知渠道")
@RestController
@RequestMapping("/notification")
@RequiredArgsConstructor
public class NotificationChannelController {

    private final NotificationPreferenceService notificationService;

    @Operation(summary = "查询业务通知偏好")
    @GetMapping("/preferences")
    public ApiResponse<List<NotificationPreferenceVO>> listPreferences(@CurrentUserId String userId) {
        return ApiResponse.success(notificationService.listPreferences(IdCodec.decode(userId)));
    }

    @Operation(summary = "更新业务通知偏好")
    @PutMapping("/preferences")
    public ApiResponse<List<NotificationPreferenceVO>> updatePreferences(
            @CurrentUserId String userId,
            @Valid @RequestBody NotificationPreferenceUpdateReq req) {
        return ApiResponse.success(notificationService.updatePreferences(IdCodec.decode(userId), req));
    }
}
