package top.aiolife.wardrobe.convertor;

import org.mapstruct.AfterMapping;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.wardrobe.pojo.entity.WardrobeCategoryEntity;
import top.aiolife.wardrobe.pojo.req.CategoryReq;
import top.aiolife.wardrobe.pojo.req.WardrobeCategorySaveReq;
import top.aiolife.wardrobe.pojo.req.WardrobeItemReq;
import top.aiolife.wardrobe.pojo.req.WardrobeItemSaveReq;
import top.aiolife.wardrobe.pojo.vo.WardrobePresetVO;

@Mapper(builder = @Builder(disableBuilder = true))
public interface WardrobeApiConvertor {
    WardrobePresetVO toPreset(WardrobeCategoryEntity entity);

    WardrobeApiConvertor INSTANCE = Mappers.getMapper(WardrobeApiConvertor.class);

    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.IGNORE)
    WardrobeItemReq fromWardrobeItemSaveReq(WardrobeItemSaveReq request);

    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.IGNORE)
    CategoryReq fromWardrobeCategorySaveReq(WardrobeCategorySaveReq request);

    @AfterMapping
    default void restoreProvidedFields(UpdateFields request, @MappingTarget UpdateFields target) {
        target.copyProvidedFieldsFrom(request);
    }
}
