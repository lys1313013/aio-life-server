package top.aiolife.household.convertor;

import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.MappingTarget;
import org.mapstruct.factory.Mappers;
import top.aiolife.household.pojo.entity.HouseholdItemEntity;
import top.aiolife.household.pojo.req.HouseholdItemReq;
import top.aiolife.household.pojo.vo.HouseholdItemVO;

@Mapper(builder = @Builder(disableBuilder = true))
public interface HouseholdConvertor {
    HouseholdConvertor INSTANCE = Mappers.getMapper(HouseholdConvertor.class);
    void apply(HouseholdItemReq form, @MappingTarget HouseholdItemEntity row);
    HouseholdItemVO toVO(HouseholdItemEntity row);
}
