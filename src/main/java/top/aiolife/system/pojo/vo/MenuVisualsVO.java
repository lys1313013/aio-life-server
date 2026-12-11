package top.aiolife.system.pojo.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

public record MenuVisualsVO(List<MenuVisualVO> menus, Map<String, MenuVisualVO> cards,
                            @JsonInclude(JsonInclude.Include.NON_NULL) List<String> bindingRequiredPaths) {}
