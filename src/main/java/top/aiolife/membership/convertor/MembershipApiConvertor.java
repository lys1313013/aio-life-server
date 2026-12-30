package top.aiolife.membership.convertor;

import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;
import top.aiolife.membership.pojo.req.MembershipCreateReq;
import top.aiolife.membership.pojo.req.MembershipReq;

@Mapper(builder = @Builder(disableBuilder = true))
public interface MembershipApiConvertor {
    MembershipApiConvertor INSTANCE = Mappers.getMapper(MembershipApiConvertor.class);

    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.IGNORE)
    MembershipReq fromMembershipCreateReq(MembershipCreateReq request);
}
