package top.aiolife.wardrobe.pojo.vo;

import java.util.List;

public record WardrobeOutfitPageVO(
        List<WardrobeOutfitVO> items, int total, List<String> scenes) {
}
