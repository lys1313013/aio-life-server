package top.aiolife.mcp.registry;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import top.aiolife.mcp.adapter.McpToolSchemaAdapter;
import top.aiolife.mcp.api.McpController;
import top.aiolife.mcp.invoker.McpToolInvoker;
import top.aiolife.record.mcp.DashboardMcpTools;
import top.aiolife.record.mcp.TaskMcpTools;
import top.aiolife.record.notification.HomeCardReminderService;
import top.aiolife.record.service.ITaskService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class McpToolRegistryTest {

    @Test
    void 工具目录保留零参数和单对象定义且HTTP与SDK使用相同说明和约束() {
        try (var context = new GenericApplicationContext()) {
            context.registerBean(
                    DashboardMcpTools.class, () -> new DashboardMcpTools(mock(HomeCardReminderService.class)));
            context.registerBean(TaskMcpTools.class, () -> new TaskMcpTools(mock(ITaskService.class)));
            context.refresh();
            var registry = new McpToolRegistry(context, new McpToolSchemaAdapter());
            registry.init();

            var dashboard = registry.getTool("dashboard_cards").mcpTool();
            assertEquals(Map.of(), dashboard.inputSchema().get("properties"));
            assertEquals(List.of(), dashboard.inputSchema().get("required"));
            assertEquals(false, dashboard.inputSchema().get("additionalProperties"));

            var pending = registry.getTool("dashboard_pending_reminders").mcpTool();
            assertEquals(dashboard.inputSchema(), pending.inputSchema());
            assertTrue(dashboard.description().contains(pending.name()));

            var task = registry.getTool("task_update").mcpTool();
            assertEquals("task_update", task.name());
            assertTrue(task.description().contains("省略保留"));
            assertEquals(List.of("id", "version"), task.inputSchema().get("required"));
            var fields = (Map<?, ?>) task.inputSchema().get("properties");
            var id = (Map<?, ?>) fields.get("id");
            assertEquals("string", id.get("type"));
            assertEquals("^[1-9][0-9]*$", id.get("pattern"));
            assertEquals("从 task_list 获取的任务 ID 字符串", id.get("description"));

            var response = new McpController(registry, mock(McpToolInvoker.class)).listTools();
            assertEquals(0, response.getCode());
            assertEquals(registry.getAllTools().size(), response.getData().size());
            for (var item : response.getData()) {
                var tool = registry.getTool((String) item.get("name")).mcpTool();
                assertEquals(
                        Map.of(
                                "name",
                                tool.name(),
                                "description",
                                tool.description(),
                                "inputSchema",
                                tool.inputSchema()),
                        item);
            }
        }
    }
}
