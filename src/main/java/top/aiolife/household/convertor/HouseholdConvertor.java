package top.aiolife.household.convertor;

import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;
import top.aiolife.household.pojo.entity.HouseholdItemEntity;
import top.aiolife.household.pojo.req.HouseholdItemReq;
import top.aiolife.household.pojo.vo.HouseholdItemVO;

@Mapper(builder = @Builder(disableBuilder = true), unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface HouseholdConvertor {
    HouseholdConvertor INSTANCE = Mappers.getMapper(HouseholdConvertor.class);

    /** 主键、归属、订单来源、删除状态和审计字段由服务层与持久化层维护。 */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "sortOrder", ignore = true)
    @Mapping(target = "sourcePlatform", ignore = true)
    @Mapping(target = "sourceOrderId", ignore = true)
    @Mapping(target = "sourceProductId", ignore = true)
    @Mapping(target = "sourceItemId", ignore = true)
    @Mapping(target = "sourceUnitIndex", ignore = true)
    @Mapping(target = "isDeleted", ignore = true)
    @Mapping(target = "createUser", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateUser", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    void apply(HouseholdItemReq form, @MappingTarget HouseholdItemEntity row);

    /** HouseholdService 查询封面和分类名称，计算实际到期日和更换日。 */
    @Mapping(target = "fileId", ignore = true)
    @Mapping(target = "typeName", ignore = true)
    @Mapping(target = "effectiveExpiryDate", ignore = true)
    @Mapping(target = "replacementDate", ignore = true)
    HouseholdItemVO toVO(HouseholdItemEntity row);
}
