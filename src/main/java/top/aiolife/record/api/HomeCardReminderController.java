package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.notification.HomeCardReminderService;
import top.aiolife.record.pojo.vo.HomeCardReminderVO;
import top.aiolife.system.pojo.req.HomeCardToggleReq;

@Tag(name = "通知渠道")
@RestController
@RequestMapping("/notification/home-cards")
@RequiredArgsConstructor
public class HomeCardReminderController {
    private final HomeCardReminderService reminders;

    @Operation(summary = "查询首页概览提醒设置")
    @GetMapping
    public ApiResponse<List<HomeCardReminderVO>> list(@CurrentUserId String userId) {
        return ApiResponse.success(reminders.list(IdCodec.decode(userId)));
    }

    @Operation(summary = "设置首页概览未完成提醒")
    @PutMapping("/{cardKey}")
    public ApiResponse<HomeCardReminderVO> toggle(@CurrentUserId String userId, @PathVariable String cardKey,
                                                  @Valid @RequestBody HomeCardToggleReq request) {
        return ApiResponse.success(reminders.toggle(IdCodec.decode(userId), cardKey, request.isEnabled()));
    }
}
