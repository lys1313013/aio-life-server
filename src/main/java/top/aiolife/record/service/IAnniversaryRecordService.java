package top.aiolife.record.service;

import java.util.List;
import com.baomidou.mybatisplus.extension.service.IService;
import top.aiolife.record.pojo.entity.AnniversaryRecordEntity;
import top.aiolife.record.pojo.req.AnniversaryRecordUpdateReq;

/**
 * 纪念日 Service
 *
 * @author Lys
 * @date 2026/04/18
 */
public interface IAnniversaryRecordService extends IService<AnniversaryRecordEntity> {
    List<AnniversaryRecordEntity> listForUser(long userId, Integer isPinned);

    AnniversaryRecordEntity getOwned(long userId, long id);

    AnniversaryRecordEntity createForUser(long userId, AnniversaryRecordEntity entity);

    AnniversaryRecordEntity updateForUser(long userId, AnniversaryRecordUpdateReq request);

    AnniversaryRecordEntity setPinned(long userId, long id, int isPinned);

    void reorderPinned(long userId, List<Long> ids);

    void deleteForUser(long userId, List<String> ids);
}
