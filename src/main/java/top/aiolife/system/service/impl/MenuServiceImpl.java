package top.aiolife.system.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.pojo.entity.SysMenuEntity;
import top.aiolife.system.pojo.req.MenuSaveReq;
import top.aiolife.system.pojo.vo.MenuAdminVO;
import top.aiolife.system.pojo.vo.MenuRouteVO;
import top.aiolife.system.pojo.vo.MenuSearchKeywordsVO;
import top.aiolife.system.service.IMenuService;
import top.aiolife.system.service.MenuAccessReader;
import top.aiolife.system.service.MenuClient;
import top.aiolife.system.service.MenuVisualService;

/**
 * 菜单服务实现类
 *
 * @author Ethan
 * @date 2026/04/19
 */
@Service
@RequiredArgsConstructor
public class MenuServiceImpl implements IMenuService {

    private static final Set<String> ALLOWED_LAYOUT_COMPONENTS = Set.of("BasicLayout", "IFrameView");

    private static final String REQUIRED_BINDING = "requiredBindingPlatform";
    private static final Set<String> BINDING_PLATFORMS =
            Set.of("github", "leetcode", "csdn", "shanbay", "duolingo", "douban", "weread");
    private static final Set<String> FIXED_ENTRY_PATHS = Set.of(
            "/mcp/tools",
            "/mcp/api-keys",
            "/message",
            "/time/my-categories",
            "/my-hub/exercise/category-config",
            "/time/category-admin",
            "/system/wardrobe-categories");
    private static final Set<String> RECOVERY_MENU_PATHS = Set.of("/profile", "/system", "/system/menu");

    private final ISysMenuMapper sysMenuMapper;
    private final UserThirdPartyAccountMapper accountMapper;

    private final ObjectMapper objectMapper;
    private final MenuAccessReader menuAccessReader;

    private record Availability(List<SysMenuEntity> menus, List<String> bindingRequiredPaths) {}

    @Override
    public Set<String> getRoleMenuPaths(List<String> roles) {
        var all = menuAccessReader.getUndeletedMenus();
        Set<String> paths = new HashSet<>();
        for (var client : MenuClient.values()) {
            for (var menu : roleMenus(MenuAccessReader.visibleMenus(all, client), roles)) {
                paths.add(menu.getPath());
            }
        }
        return paths;
    }

    @Override
    public MenuVisualNavigation getMenuVisualNavigation(long userId, List<String> roles, MenuClient client) {
        var all = menuAccessReader.getUndeletedMenus();
        var roleMenus = roleMenus(MenuAccessReader.visibleMenus(all, client), roles);
        var availability = availability(userId, roleMenus);
        // 时迹由移动端底栏进入。仅借用同一份菜单数据中当前角色可见的 Web 图标和颜色。
        List<MenuRouteVO> cardOnlyRoutes = List.of();
        if (client == MenuClient.MOBILE
                && roleMenus.stream().noneMatch(m -> MenuVisualService.isTimeMenu(m.getPath()))) {
            cardOnlyRoutes = roleMenus(MenuAccessReader.visibleMenus(all, MenuClient.WEB), roles).stream()
                    .filter(m -> MenuVisualService.isTimeMenu(m.getPath()))
                    .map(this::toRoute)
                    .toList();
        }
        // 首页卡片权限仍按角色和展示端判断，未绑定时沿用业务空态。
        return new MenuVisualNavigation(buildTree(roleMenus), availability.bindingRequiredPaths(), cardOnlyRoutes);
    }

    @Override
    public List<MenuRouteVO> getAccessibleMenuTree(long userId, List<String> roles, MenuClient client) {
        return buildTree(availability(userId, roles, client).menus());
    }

    @Override
    public MenuSearchKeywordsVO searchKeywords(long userId, List<String> roles, MenuClient client, String version) {
        // 按当前授权集合与实际内容生成版本，避免同一秒内多次编辑、删除或清空漏刷。
        var items = availability(userId, roles, client).menus().stream()
                .map(menu -> new MenuSearchKeywordsVO.Item(menu.getId().toString(), menu.getSearchKeywords()))
                .toList();
        String current = DigestUtil.sha256Hex(objectMapper.writeValueAsBytes(items));
        return new MenuSearchKeywordsVO(current, current.equals(version) ? null : items);
    }

    @Override
    public Set<Long> getAccessibleMenuIds(long userId, List<String> roles, MenuClient client) {
        return availability(userId, roles, client).menus().stream()
                .map(SysMenuEntity::getId)
                .collect(Collectors.toSet());
    }

    @Override
    public List<Map<String, Object>> listAccessibleLeaves(long userId, List<String> roles, MenuClient client) {
        List<SysMenuEntity> accessible = availability(userId, roles, client).menus();
        Map<Long, SysMenuEntity> byId = byId(accessible);
        return accessible.stream()
                .filter(this::isLeaf)
                .map(m -> toLeafMap(m, byId))
                .toList();
    }

    private Availability availability(long userId, List<String> roles, MenuClient client) {
        return availability(userId, roleMenus(menuAccessReader.getEnabledMenus(client), roles));
    }

    private List<SysMenuEntity> roleMenus(List<SysMenuEntity> visible, List<String> roles) {
        var enabled =
                visible.stream().filter(m -> isRoleAllowed(m.getRoles(), roles)).toList();
        var enabledById = byId(enabled);
        // 父级停用或无角色权限时，不能暴露后代或提示用户绑定。孤立节点和循环也不暴露。
        return enabled.stream()
                .filter(menu -> connectedToRoot(menu, enabledById))
                .toList();
    }

    private Availability availability(long userId, List<SysMenuEntity> roleMenus) {
        Map<Long, Object> requirements = new HashMap<>();
        for (var menu : roleMenus) {
            var meta = readMeta(menu.getMeta());
            if (meta.containsKey(REQUIRED_BINDING)) {
                requirements.put(menu.getId(), meta.get(REQUIRED_BINDING));
            }
        }
        if (requirements.isEmpty()) {
            return new Availability(roleMenus, List.of());
        }

        var enabledById = byId(roleMenus);
        var bound = Set.copyOf(accountMapper.selectBoundPlatformsForNavigation(userId));
        var allowedByBinding = byId(roleMenus.stream()
                .filter(menu -> {
                    if (!requirements.containsKey(menu.getId())) {
                        return true;
                    }
                    return requirements.get(menu.getId()) instanceof String platform
                            && BINDING_PLATFORMS.contains(platform)
                            && bound.contains(platform);
                })
                .toList());
        List<SysMenuEntity> available = new ArrayList<>();
        List<String> bindingRequiredPaths = new ArrayList<>();
        Set<Long> affectedParents = new HashSet<>();
        for (var menu : roleMenus) {
            if (allowedByBinding.containsKey(menu.getId()) && connectedToRoot(menu, allowedByBinding)) {
                available.add(menu);
            } else {
                bindingRequiredPaths.add(menu.getPath());
                Long parent = menu.getParentId();
                while (parent != null && affectedParents.add(parent)) {
                    parent = enabledById.get(parent).getParentId();
                }
            }
        }

        // 绑定条件过滤后，上级纯目录只在还有可访问子项时出现。
        boolean removed;
        do {
            Set<Long> parents = available.stream()
                    .map(SysMenuEntity::getParentId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            removed = available.removeIf(menu ->
                    affectedParents.contains(menu.getId()) && !parents.contains(menu.getId()) && isDirectory(menu));
        } while (removed);
        return new Availability(available, bindingRequiredPaths);
    }

    private Map<Long, SysMenuEntity> byId(List<SysMenuEntity> menus) {
        return menus.stream().collect(Collectors.toMap(SysMenuEntity::getId, menu -> menu));
    }

    private boolean connectedToRoot(SysMenuEntity menu, Map<Long, SysMenuEntity> byId) {
        Set<Long> visited = new HashSet<>();
        SysMenuEntity cursor = menu;
        while (cursor != null && visited.add(cursor.getId())) {
            Long parent = cursor.getParentId();
            if (parent == null) {
                return true;
            }
            cursor = byId.get(parent);
        }
        return false;
    }

    private boolean isDirectory(SysMenuEntity menu) {
        return !StringUtils.hasText(menu.getComponent())
                || "BasicLayout".equals(menu.getComponent().trim());
    }

    private boolean isLeaf(SysMenuEntity m) {
        String component = m.getComponent();
        if (!StringUtils.hasText(component)) {
            return false;
        }
        if (ALLOWED_LAYOUT_COMPONENTS.contains(component.trim())) {
            return false;
        }
        Map<String, Object> meta = readMeta(m.getMeta());
        if (Boolean.TRUE.equals(meta.get("hideInMenu"))) {
            return false;
        }
        return true;
    }

    private Map<String, Object> toLeafMap(SysMenuEntity m, Map<Long, SysMenuEntity> byId) {
        Map<String, Object> meta = readMeta(m.getMeta());
        Map<String, Object> row = new HashMap<>();
        row.put("menuId", m.getId());
        row.put("title", meta.get("title"));
        row.put("icon", MenuVisualService.normalizeIcon(meta.get("icon")));
        row.put("color", MenuVisualService.normalizeColor(m.getIconColor()));
        row.put("path", m.getPath());
        row.put("searchKeywords", m.getSearchKeywords());
        row.put("target", meta.get("link") == null ? "self" : "blank");
        row.put("parentId", m.getParentId());
        SysMenuEntity parent = m.getParentId() == null ? null : byId.get(m.getParentId());
        if (parent != null) {
            Map<String, Object> parentMeta = readMeta(parent.getMeta());
            row.put("parentTitle", parentMeta.get("title"));
        }
        return row;
    }

    @Override
    public List<MenuAdminVO> getAdminMenuTree() {
        List<SysMenuEntity> list = listAllMenus();
        return buildAdminTree(list);
    }

    @Override
    public MenuAdminVO create(MenuSaveReq req, long userId) throws Exception {
        validateReq(req, false);
        validateBinding(req.getMeta(), req.getPath());

        SysMenuEntity entity = new SysMenuEntity();
        fillEntity(entity, req);
        entity.fillCreateCommonField(userId);
        sysMenuMapper.insert(entity);

        return toAdminVo(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MenuAdminVO update(long id, MenuSaveReq req, long userId) throws Exception {
        validateReq(req, true);

        SysMenuEntity exist = sysMenuMapper.selectById(id);
        if (exist == null || !Objects.equals(exist.getIsDeleted(), 0)) {
            throw new IllegalArgumentException("菜单不存在");
        }

        if (StringUtils.hasText(req.getPath()) && !Objects.equals(req.getPath(), exist.getPath())) {
            if (existsPath(req.getPath(), id)) {
                throw new IllegalArgumentException("path 已存在");
            }
        }

        validateBinding(
                req.hasField("meta") ? req.getMeta() : readMeta(exist.getMeta()),
                req.getPath() != null ? req.getPath() : exist.getPath());
        var patch = new SysMenuEntity();
        fillEntity(patch, req);
        patch.fillUpdateCommonField(userId);
        var update = new LambdaUpdateWrapper<SysMenuEntity>()
                .eq(SysMenuEntity::getId, id)
                .set(req.hasField("parentId"), SysMenuEntity::getParentId, patch.getParentId())
                .set(req.getName() != null, SysMenuEntity::getName, patch.getName())
                .set(req.getPath() != null, SysMenuEntity::getPath, patch.getPath())
                .set(
                        req.getSearchKeywords() != null,
                        SysMenuEntity::getSearchKeywords,
                        patch.getSearchKeywords(),
                        "typeHandler=" + StringListJsonTypeHandler.class.getName())
                .set(req.hasField("iconColor"), SysMenuEntity::getIconColor, patch.getIconColor())
                .set(req.hasField("component"), SysMenuEntity::getComponent, patch.getComponent())
                .set(req.hasField("redirect"), SysMenuEntity::getRedirect, patch.getRedirect())
                .set(req.hasField("roles"), SysMenuEntity::getRoles, patch.getRoles())
                .set(req.hasField("meta"), SysMenuEntity::getMeta, patch.getMeta())
                .set(req.getSortOrder() != null, SysMenuEntity::getSortOrder, patch.getSortOrder())
                .set(req.getVisibleClients() != null, SysMenuEntity::getVisibleClients, patch.getVisibleClients())
                .set(SysMenuEntity::getUpdateUser, patch.getUpdateUser())
                .set(SysMenuEntity::getUpdateTime, patch.getUpdateTime());
        if (sysMenuMapper.update(null, update) != 1) {
            throw new IllegalArgumentException("菜单不存在");
        }
        return toAdminVo(sysMenuMapper.selectById(id));
    }

    @Override
    public MenuAdminVO updateVisibleClients(long id, int visibleClients, long userId) {
        validateVisibleClients(visibleClients);
        SysMenuEntity exist = sysMenuMapper.selectById(id);
        if (exist == null || !Objects.equals(exist.getIsDeleted(), 0)) {
            throw new IllegalArgumentException("菜单不存在");
        }
        SysMenuEntity patch = new SysMenuEntity();
        patch.fillUpdateCommonField(userId);
        sysMenuMapper.update(
                null,
                new LambdaUpdateWrapper<SysMenuEntity>()
                        .eq(SysMenuEntity::getId, id)
                        .set(SysMenuEntity::getVisibleClients, visibleClients)
                        .set(SysMenuEntity::getUpdateUser, patch.getUpdateUser())
                        .set(SysMenuEntity::getUpdateTime, patch.getUpdateTime()));
        return toAdminVo(sysMenuMapper.selectById(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MenuAdminVO updateSort(long id, int sort, long userId) throws Exception {
        var patch = new MenuSaveReq();
        patch.setSortOrder(sort);
        return update(id, patch, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(long id, long userId) {
        SysMenuEntity exist = sysMenuMapper.selectById(id);
        if (exist == null || !Objects.equals(exist.getIsDeleted(), 0)) {
            throw new IllegalArgumentException("菜单不存在或已删除");
        }

        // 核心菜单保护（系统管理 / 权限菜单禁止删除）
        if ("/system".equals(exist.getPath()) || "/system/menu".equals(exist.getPath())) {
            throw new IllegalArgumentException("核心菜单不允许删除");
        }

        // 检查是否存在子菜单
        LambdaQueryWrapper<SysMenuEntity> childWrapper = new LambdaQueryWrapper<>();
        childWrapper.eq(SysMenuEntity::getParentId, id);
        childWrapper.eq(SysMenuEntity::getIsDeleted, 0);
        if (sysMenuMapper.selectCount(childWrapper) > 0) {
            throw new IllegalArgumentException("该菜单下存在子菜单，请先删除或移走子菜单");
        }

        // 逻辑删除
        exist.fillUpdateCommonField(userId);
        sysMenuMapper.updateById(exist);
        sysMenuMapper.deleteById(id);
    }

    private List<SysMenuEntity> listAllMenus() {
        LambdaQueryWrapper<SysMenuEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMenuEntity::getIsDeleted, 0);
        wrapper.orderByAsc(SysMenuEntity::getSortOrder);
        wrapper.orderByAsc(SysMenuEntity::getId);
        return sysMenuMapper.selectList(wrapper);
    }

    private boolean existsPath(String path, Long ignoreId) {
        if (!StringUtils.hasText(path)) {
            return false;
        }
        LambdaQueryWrapper<SysMenuEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMenuEntity::getIsDeleted, 0);
        wrapper.eq(SysMenuEntity::getPath, path);
        if (ignoreId != null) {
            wrapper.ne(SysMenuEntity::getId, ignoreId);
        }
        return sysMenuMapper.selectCount(wrapper) > 0;
    }

    private void validateVisibleClients(Integer visibleClients) {
        if (visibleClients != null && (visibleClients < 0 || (visibleClients & ~MenuClient.ALL) != 0)) {
            throw new IllegalArgumentException("展示端只能包含 Web 和移动端");
        }
    }

    private void validateReq(MenuSaveReq req, boolean isUpdate) {
        if (req == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        validateVisibleClients(req.getVisibleClients());
        if ((!isUpdate || req.getPath() != null) && !StringUtils.hasText(req.getPath())) {
            throw new IllegalArgumentException("path 不能为空");
        }
        if (req.getPath() != null && FIXED_ENTRY_PATHS.contains(req.getPath().trim())) {
            throw new IllegalArgumentException("系统固定入口不能注册为菜单");
        }
        if (!isUpdate && existsPath(req.getPath(), null)) {
            throw new IllegalArgumentException("path 已存在");
        }
        if ((!isUpdate || req.getName() != null) && !StringUtils.hasText(req.getName())) {
            throw new IllegalArgumentException("name 不能为空");
        }
        if (StringUtils.hasText(req.getPath()) && req.getPath().length() > 255) {
            throw new IllegalArgumentException("path 过长");
        }
        if (StringUtils.hasText(req.getIconColor())
                && !req.getIconColor().trim().matches("^#[0-9a-fA-F]{6}$")) {
            throw new IllegalArgumentException("图标颜色必须为六位十六进制颜色，如 #427bea");
        }
        if (StringUtils.hasText(req.getComponent())) {
            validateComponent(req.getComponent());
        }
    }

    private void validateBinding(Map<String, Object> meta, String path) {
        if (meta == null || !meta.containsKey(REQUIRED_BINDING)) {
            return;
        }
        if (!(meta.get(REQUIRED_BINDING) instanceof String platform) || !BINDING_PLATFORMS.contains(platform)) {
            throw new IllegalArgumentException("菜单显示所需账号的平台无效");
        }
        if (RECOVERY_MENU_PATHS.contains(path)) {
            throw new IllegalArgumentException("个人中心及核心管理菜单不能依赖账号绑定");
        }
    }

    private void validateComponent(String component) {
        String c = component.trim();
        if (ALLOWED_LAYOUT_COMPONENTS.contains(c)) {
            return;
        }
        if (c.contains("..")) {
            throw new IllegalArgumentException("component 不合法");
        }
        if (c.startsWith("http://") || c.startsWith("https://")) {
            throw new IllegalArgumentException("component 不支持 URL");
        }
        if (!c.matches("^[a-zA-Z0-9_\\-\\/]+$")) {
            throw new IllegalArgumentException("component 不合法");
        }
    }

    private List<String> normalizeKeywords(List<String> words) {
        if (words.size() > 50) {
            throw new IllegalArgumentException("搜索关键词最多 50 个");
        }
        Map<String, String> unique = new LinkedHashMap<>();
        for (String word : words) {
            String text = Normalizer.normalize(word, Normalizer.Form.NFKC).strip();
            if (text.isBlank() || text.length() > 64) {
                throw new IllegalArgumentException("单个搜索关键词长度应为 1 至 64 个字符");
            }
            unique.putIfAbsent(text.toLowerCase(Locale.ROOT), text);
        }
        return List.copyOf(unique.values());
    }

    private void fillEntity(SysMenuEntity entity, MenuSaveReq req) throws Exception {
        entity.setParentId(req.getParentId());
        entity.setName(req.getName());
        if (req.getSearchKeywords() != null) {
            entity.setSearchKeywords(normalizeKeywords(req.getSearchKeywords()));
        } else {
            entity.setSearchKeywords(List.of());
        }
        entity.setIconColor(
                StringUtils.hasText(req.getIconColor()) ? req.getIconColor().trim() : null);
        if (StringUtils.hasText(req.getPath())) {
            entity.setPath(req.getPath());
        }
        entity.setComponent(
                StringUtils.hasText(req.getComponent()) ? req.getComponent().trim() : null);
        entity.setRedirect(
                StringUtils.hasText(req.getRedirect()) ? req.getRedirect().trim() : null);
        entity.setRoles(StringUtils.hasText(req.getRoles()) ? req.getRoles().trim() : null);
        entity.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        entity.setMeta(req.getMeta() == null ? null : objectMapper.writeValueAsString(req.getMeta()));
        if (req.getVisibleClients() != null || entity.getVisibleClients() == null) {
            entity.setVisibleClients(req.getVisibleClients() == null ? MenuClient.ALL : req.getVisibleClients());
        }
    }

    private List<MenuRouteVO> buildTree(List<SysMenuEntity> list) {
        Map<Long, List<SysMenuEntity>> childrenMap = new HashMap<>();
        for (SysMenuEntity entity : list) {
            childrenMap
                    .computeIfAbsent(entity.getParentId(), k -> new ArrayList<>())
                    .add(entity);
        }
        for (List<SysMenuEntity> children : childrenMap.values()) {
            children.sort(Comparator.comparing(SysMenuEntity::getSortOrder).thenComparing(SysMenuEntity::getId));
        }

        return buildChildren(null, childrenMap);
    }

    private List<MenuRouteVO> buildChildren(Long parentId, Map<Long, List<SysMenuEntity>> childrenMap) {
        List<SysMenuEntity> children = childrenMap.getOrDefault(parentId, List.of());
        List<MenuRouteVO> result = new ArrayList<>();
        for (SysMenuEntity entity : children) {
            MenuRouteVO vo = toRoute(entity);
            List<MenuRouteVO> next = buildChildren(entity.getId(), childrenMap);
            if (!next.isEmpty()) {
                vo.setChildren(next);
            }
            result.add(vo);
        }
        return result;
    }

    private List<MenuAdminVO> buildAdminTree(List<SysMenuEntity> list) {
        Map<Long, List<SysMenuEntity>> childrenMap = new HashMap<>();
        for (SysMenuEntity entity : list) {
            childrenMap
                    .computeIfAbsent(entity.getParentId(), k -> new ArrayList<>())
                    .add(entity);
        }
        for (List<SysMenuEntity> children : childrenMap.values()) {
            children.sort(Comparator.comparing(SysMenuEntity::getSortOrder).thenComparing(SysMenuEntity::getId));
        }

        return buildAdminChildren(null, childrenMap);
    }

    private List<MenuAdminVO> buildAdminChildren(Long parentId, Map<Long, List<SysMenuEntity>> childrenMap) {
        List<SysMenuEntity> children = childrenMap.getOrDefault(parentId, List.of());
        List<MenuAdminVO> result = new ArrayList<>();
        for (SysMenuEntity entity : children) {
            MenuAdminVO vo = toAdminVo(entity);
            List<MenuAdminVO> next = buildAdminChildren(entity.getId(), childrenMap);
            if (!next.isEmpty()) {
                vo.setChildren(next);
            }
            result.add(vo);
        }
        return result;
    }

    private MenuRouteVO toRoute(SysMenuEntity entity) {
        MenuRouteVO vo = new MenuRouteVO();
        vo.setId(entity.getId());
        vo.setPath(entity.getPath());
        vo.setSearchKeywords(entity.getSearchKeywords());
        vo.setName(entity.getName());
        vo.setComponent(entity.getComponent());
        vo.setIconColor(MenuVisualService.normalizeColor(entity.getIconColor()));
        vo.setRedirect(entity.getRedirect());
        Map<String, Object> meta = readMeta(entity.getMeta());
        if (meta == null) {
            meta = new HashMap<>();
        }
        meta.put("menuId", entity.getId());
        meta.put("icon", MenuVisualService.normalizeIcon(meta.get("icon")));
        vo.setMeta(meta);
        return vo;
    }

    private MenuAdminVO toAdminVo(SysMenuEntity entity) {
        MenuAdminVO vo = new MenuAdminVO();
        vo.setId(entity.getId());
        vo.setParentId(entity.getParentId());
        vo.setPath(entity.getPath());
        vo.setSearchKeywords(entity.getSearchKeywords());
        vo.setName(entity.getName());
        vo.setComponent(entity.getComponent());
        vo.setIconColor(entity.getIconColor());
        vo.setRedirect(entity.getRedirect());
        vo.setMeta(readMeta(entity.getMeta()));
        vo.setRoles(entity.getRoles());
        vo.setSortOrder(entity.getSortOrder());
        vo.setVisibleClients(entity.getVisibleClients());
        return vo;
    }

    private Map<String, Object> readMeta(String metaJson) {
        if (!StringUtils.hasText(metaJson)) {
            return new HashMap<>();
        }
        try {
            Map<String, Object> meta = objectMapper.readValue(metaJson, new TypeReference<Map<String, Object>>() {});
            return meta == null ? new HashMap<>() : meta;
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    private boolean isRoleAllowed(String menuRoles, List<String> userRoles) {
        if (userRoles != null && userRoles.contains("admin")) {
            return true;
        }
        // 没有指定角色，允许所有用户访问
        if (!StringUtils.hasText(menuRoles)) {
            return true;
        }
        Set<String> allowed = parseRoles(menuRoles);
        if (allowed.isEmpty()) {
            return false;
        }
        if (userRoles == null || userRoles.isEmpty()) {
            return false;
        }
        for (String role : userRoles) {
            if (allowed.contains(role)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> parseRoles(String rolesStr) {
        if (!StringUtils.hasText(rolesStr)) {
            return Set.of();
        }
        return List.of(rolesStr.split(",")).stream()
                .map(String::trim)
                .filter(StringUtils::hasText)
                .collect(Collectors.toCollection(HashSet::new));
    }
}
