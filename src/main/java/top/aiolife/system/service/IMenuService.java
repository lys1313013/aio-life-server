package top.aiolife.system.service;

import top.aiolife.system.pojo.req.MenuSaveReq;
import top.aiolife.system.pojo.vo.MenuAdminVO;
import top.aiolife.system.pojo.vo.MenuRouteVO;
import top.aiolife.system.pojo.vo.MenuSearchKeywordsVO;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 菜单服务接口
 *
 * @author Ethan
 * @date 2026/04/19
 */
public interface IMenuService {

    record MenuVisualNavigation(List<MenuRouteVO> roleRoutes, List<String> bindingRequiredPaths,
                                List<MenuRouteVO> cardOnlyRoutes) {
        public MenuVisualNavigation(List<MenuRouteVO> roleRoutes, List<String> bindingRequiredPaths) {
            this(roleRoutes, bindingRequiredPaths, List.of());
        }
    }

    /** 各端分别检查角色和完整父链，返回任一端可见的路径。 */
    Set<String> getRoleMenuPaths(List<String> roles);

    MenuVisualNavigation getMenuVisualNavigation(long userId, List<String> roles, MenuClient client);

    List<MenuRouteVO> getAccessibleMenuTree(long userId, List<String> roles, MenuClient client);

    MenuSearchKeywordsVO searchKeywords(long userId, List<String> roles, MenuClient client, String version);

    Set<Long> getAccessibleMenuIds(long userId, List<String> roles, MenuClient client);

    List<Map<String, Object>> listAccessibleLeaves(long userId, List<String> roles, MenuClient client);

    /**
     * 获取菜单树（管理端）。
     *
     * @return 全量菜单树
     */
    List<MenuAdminVO> getAdminMenuTree();

    /**
     * 新增菜单节点。
     *
     * @param req 菜单保存请求体
     * @param userId 操作人ID
     * @return 新增后的菜单节点
     * @throws Exception 参数或持久化异常
     */
    MenuAdminVO create(MenuSaveReq req, long userId) throws Exception;

    /**
     * 更新菜单节点。
     *
     * @param id 菜单ID
     * @param req 菜单保存请求体
     * @param userId 操作人ID
     * @return 更新后的菜单节点
     * @throws Exception 参数或持久化异常
     */
    MenuAdminVO update(long id, MenuSaveReq req, long userId) throws Exception;

    /**
     * 更新菜单启用状态。
     *
     * @param id 菜单ID
     * @param visibleClients 展示端位掩码（1=Web，2=移动端）
     * @param userId 操作人ID
     * @return 更新后的菜单节点
     * @throws Exception 参数或持久化异常
     */
    MenuAdminVO updateVisibleClients(long id, int visibleClients, long userId);

    MenuAdminVO updateSort(long id, int sort, long userId) throws Exception;

    /**
     * 删除菜单节点（逻辑删除）。
     *
     * @param id 菜单ID
     * @param userId 操作人ID
     */
    void delete(long id, long userId);

}
