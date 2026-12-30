package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.UserDictDataMapper;
import top.aiolife.record.mapper.WechatBillRuleMapper;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.entity.WechatBillRuleEntity;
import top.aiolife.record.pojo.req.WechatBillRuleSaveReq;
import top.aiolife.record.pojo.req.WechatBillRuleUpdateReq;
import top.aiolife.record.pojo.vo.UserDictDataVO;
import top.aiolife.record.pojo.vo.WechatBillRuleVO;

@Service
@RequiredArgsConstructor
public class WechatBillRuleService {
    private final WechatBillRuleMapper rules;
    private final UserDictDataMapper dictionaries;

    public List<WechatBillRuleVO> listRules(boolean admin) {
        return rules.listRules(admin);
    }

    /** 管理员自己的字典覆盖不影响全局配置。 */
    public List<UserDictDataVO> publicTypes() {
        var types = dictionaries.selectList(Wrappers.<UserDictDataEntity>lambdaQuery()
                .isNull(UserDictDataEntity::getUserId)
                .isNull(UserDictDataEntity::getTemplateId)
                .eq(UserDictDataEntity::getDictType, DictTypeEnum.EXP_TYPE.getValue())
                .orderByAsc(UserDictDataEntity::getSortOrder, UserDictDataEntity::getId));
        return RecordApiConvertor.INSTANCE.toUserDictDataVOList(types);
    }

    @Transactional(rollbackFor = Exception.class)
    public WechatBillRuleVO update(long id, WechatBillRuleUpdateReq patch, long userId) {
        var old = rules.lockById(id);
        if (old == null) {
            throw new IllegalArgumentException("规则不存在或已删除");
        }
        var request = new WechatBillRuleSaveReq();
        request.setKeyword(patch.hasField("keyword") ? patch.getKeyword() : old.getKeyword());
        request.setGoodsKeyword(patch.hasField("goodsKeyword") ? patch.getGoodsKeyword() : old.getGoodsKeyword());
        request.setTransactionTypeKeyword(
                patch.hasField("transactionTypeKeyword")
                        ? patch.getTransactionTypeKeyword()
                        : old.getTransactionTypeKeyword());
        request.setExpenseTypeId(patch.getExpenseTypeId() == null ? old.getExpenseTypeId() : patch.getExpenseTypeId());
        return save(id, request, userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public WechatBillRuleVO save(Long id, WechatBillRuleSaveReq request, long userId) {
        if (!request.isConditionPresent()) {
            throw new IllegalArgumentException("请至少填写一个匹配条件");
        }
        var type = dictionaries.lockCategory(request.getExpenseTypeId());
        if (type == null
                || type.getUserId() != null
                || type.getTemplateId() != null
                || !DictTypeEnum.EXP_TYPE.getValue().equals(type.getDictType())
                || Integer.valueOf(0).equals(type.getIsEnabled())) {
            throw new IllegalArgumentException("请选择已启用的公共支出类型");
        }
        var rule = new WechatBillRuleEntity();
        rule.setKeyword(normalize(request.getKeyword()));
        rule.setGoodsKeyword(normalize(request.getGoodsKeyword()));
        rule.setTransactionTypeKeyword(normalize(request.getTransactionTypeKeyword()));
        rule.setExpenseTypeId(type.getId());
        try {
            if (id == null) {
                rule.fillCreateCommonField(userId);
                rules.insert(rule);
            } else {
                rule.setId(id);
                rule.fillUpdateCommonField(userId);
                if (rules.updateById(rule) == 0) {
                    throw new IllegalArgumentException("规则不存在或已删除");
                }
            }
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("相同条件的规则已存在，请编辑原规则", exception);
        }
        return new WechatBillRuleVO(
                rule.getId(),
                rule.getKeyword(),
                rule.getGoodsKeyword(),
                rule.getTransactionTypeKeyword(),
                rule.getExpenseTypeId());
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip();
    }

    public void delete(long id, long userId) {
        if (rules.softDelete(id, userId) == 0) {
            throw new IllegalArgumentException("规则不存在或已删除");
        }
    }
}
