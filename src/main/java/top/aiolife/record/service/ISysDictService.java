package top.aiolife.record.service;

import java.util.List;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.pojo.entity.SysDictDataEntity;
import top.aiolife.record.pojo.entity.SysDictTypeEntity;
import top.aiolife.record.pojo.query.SysDictTypeFilterQuery;
import top.aiolife.record.pojo.query.SysDictTypeQuery;
import top.aiolife.record.pojo.req.SysDictDataUpdateReq;
import top.aiolife.record.pojo.req.SysDictTypeUpdateReq;
import top.aiolife.record.pojo.vo.SysDictTypeCountVO;

/**
 * 系统字典服务接口。
 *
 * @author Lys
 * @date 2025/10/03 14:24
 */
public interface ISysDictService {

    List<SysDictDataEntity> getDictDataByDictType(String dictType);

    /**
     * 字典类型及明细，类型不存在时返回 null。
     */
    DictTypeDetail getDictTypeDetail(String dictType);

    List<SysDictTypeCountVO> countSysDictDataByType(SysDictTypeQuery condition);

    PageResp<SysDictDataEntity> pageSysDictData(SysDictTypeQuery condition, int page, int pageSize);

    boolean createSysDictData(SysDictDataEntity entity, long userId);

    boolean updateSysDictData(long id, SysDictDataUpdateReq request, long userId);

    boolean deleteSysDictData(long id, long userId);

    PageResp<SysDictTypeEntity> pageSysDictType(SysDictTypeFilterQuery condition, int page, int pageSize);

    boolean createSysDictType(SysDictTypeEntity entity, long userId);

    boolean updateSysDictType(long id, SysDictTypeUpdateReq request, long userId);

    boolean deleteSysDictType(long id, long userId);

    record DictTypeDetail(SysDictTypeEntity type, List<SysDictDataEntity> data) {}
}
