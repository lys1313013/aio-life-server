package top.aiolife.mcp.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 将提供者的方法登记为 MCP 工具，方法名即客户端调用的工具名。 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface McpTool {

    /** 供客户端发现工具时展示的说明。 */
    String value();

    /** 明确声明只读时向客户端发送 readOnlyHint，权限仍由服务端检查。 */
    boolean readOnly() default false;

    /** 可能删除或覆盖数据的通用写入工具需向客户端明确提示。 */
    boolean destructive() default false;
}
