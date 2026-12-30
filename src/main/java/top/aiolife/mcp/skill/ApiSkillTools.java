package top.aiolife.mcp.skill;

import lombok.RequiredArgsConstructor;
import top.aiolife.docs.service.ApiSkill;
import top.aiolife.mcp.annotation.McpTool;
import top.aiolife.mcp.annotation.McpToolProvider;

/** 仅支持 tools/list 和 tools/call 的客户端也可按需读取同一份调用指南。 */
@McpToolProvider
@RequiredArgsConstructor
public class ApiSkillTools {
    private final ApiSkill skill;

    @McpTool(
            readOnly = true,
            value = "只读获取 AIO Life 的 SKILL.md 调用指南。处理时迹、任务、目标等生活数据前，若客户端未加载 aio-life-api 技能，可调用一次。无需参数。")
    public String aio_life_skill() {
        return skill.text();
    }
}
