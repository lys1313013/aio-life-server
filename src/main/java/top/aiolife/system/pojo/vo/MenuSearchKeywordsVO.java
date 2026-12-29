package top.aiolife.system.pojo.vo;

import java.util.List;

/** 当前端授权菜单的搜索词快照。版本相同时 items 为 null，空列表表示没有可用菜单。 */
public record MenuSearchKeywordsVO(String version, List<Item> items) {
    public record Item(String menuId, List<String> searchKeywords) {}
}
