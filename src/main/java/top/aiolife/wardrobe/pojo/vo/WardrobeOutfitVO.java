package top.aiolife.wardrobe.pojo.vo;

import java.time.LocalDateTime;
import java.util.List;

public record WardrobeOutfitVO(
        Long id,
        String name,
        List<String> scene,
        List<String> season,
        String displayMode,
        int rating,
        String remark,
        int version,
        boolean hasCustomOrder,
        LocalDateTime updateTime,
        List<OutfitItemVO> items) {}
