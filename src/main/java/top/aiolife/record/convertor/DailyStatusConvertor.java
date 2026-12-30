package top.aiolife.record.convertor;

import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;
import top.aiolife.record.pojo.entity.DailyStatusOptionEntity;
import top.aiolife.record.pojo.entity.DailyStatusRecordEntity;
import top.aiolife.record.pojo.vo.DailyStatusOptionVO;
import top.aiolife.record.pojo.vo.DailyStatusRecordVO;

@Mapper(builder = @Builder(disableBuilder = true), unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DailyStatusConvertor {
    DailyStatusConvertor INSTANCE = Mappers.getMapper(DailyStatusConvertor.class);

    DailyStatusRecordVO toVO(DailyStatusRecordEntity entity);

    DailyStatusOptionVO toVO(DailyStatusOptionEntity entity);
}
