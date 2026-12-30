package top.aiolife.record.mcp;

import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import lombok.RequiredArgsConstructor;
import top.aiolife.mcp.annotation.McpTool;
import top.aiolife.mcp.annotation.McpToolProvider;
import top.aiolife.record.mcp.vo.DashboardCardMcpVO;
import top.aiolife.record.notification.HomeCardReminderService;

@McpToolProvider
@RequiredArgsConstructor
public class DashboardMcpTools {

    private final HomeCardReminderService reminders;

    @McpTool(
            readOnly = true,
            value = "按首页顺序查询已开启且可见的概览卡片。reminderEnabled 表示该卡片是否开启提醒。"
                    + "未完成提醒只用 dashboard_pending_reminders，勿根据卡片数值推断。")
    public List<DashboardCardMcpVO> dashboard_cards() {
        return reminders.visibleCards(StpUtil.getLoginIdAsLong()).stream()
                .map(item -> {
                    var card = item.card();
                    return new DashboardCardMcpVO(
                            card.getType(),
                            card.getTitle(),
                            card.getValue(),
                            card.getTotalTitle(),
                            card.getTotalValue(),
                            item.reminderEnabled());
                })
                .toList();
    }

    @McpTool(readOnly = true, value = "按首页顺序查询今天应提醒的未完成卡片标题。仅包含首页可见、已开启提醒且明确未完成的卡片。" + "只提醒返回的项目，空数组时不发提醒。此查询本身不发送通知。")
    public List<String> dashboard_pending_reminders() {
        return reminders.pendingTitles(StpUtil.getLoginIdAsLong());
    }
}
