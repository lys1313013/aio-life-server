package top.aiolife.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.system.pojo.entity.SysMenuEntity;

/**
 * 系统菜单 Mapper 接口
 *
 * @author Ethan
 * @date 2026/04/19
 */
public interface ISysMenuMapper extends BaseMapper<SysMenuEntity> {
    /** 显式查询避免 MP 注入的 BaseMapper 方法忽略 @Options；禁止复用授权快照。 */
    @Select(
            "SELECT id, parent_id, name, path, search_keywords, icon_color, component, redirect, meta, roles, sort_order, visible_clients FROM sys_menu WHERE is_deleted=0 AND (visible_clients & 1) <> 0 ORDER BY sort_order,id")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Results(
            id = "menuAccess",
            value =
                    @Result(
                            column = "search_keywords",
                            property = "searchKeywords",
                            typeHandler = StringListJsonTypeHandler.class))
    List<SysMenuEntity> selectEnabledForAccessControl();

    /** 菜单锁独立于端展示状态，停用入口不能绕过已有锁。 */
    @Select(
            "SELECT id, parent_id, name, path, search_keywords, icon_color, component, redirect, meta, roles, sort_order, visible_clients FROM sys_menu WHERE is_deleted=0 ORDER BY sort_order,id")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @ResultMap("menuAccess")
    List<SysMenuEntity> selectAllForAccessControl();
}
