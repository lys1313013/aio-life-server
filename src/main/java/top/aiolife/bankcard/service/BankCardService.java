package top.aiolife.bankcard.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.bankcard.mapper.BankCardCoverTemplateMapper;
import top.aiolife.bankcard.mapper.BankCardDictionaryMapper;
import top.aiolife.bankcard.mapper.BankCardFileMapper;
import top.aiolife.bankcard.mapper.BankCardMapper;
import top.aiolife.bankcard.mapper.BankCardTagMapper;
import top.aiolife.bankcard.mapper.BankCardTagRelMapper;
import top.aiolife.bankcard.pojo.dto.BankCardTemplateCover;
import top.aiolife.bankcard.pojo.entity.BankCardEntity;
import top.aiolife.bankcard.pojo.entity.BankCardTagRelEntity;
import top.aiolife.bankcard.pojo.req.BankCardReq;
import top.aiolife.bankcard.pojo.req.BankCardTagReq;
import top.aiolife.bankcard.pojo.req.BankCardTagUpdateReq;
import top.aiolife.bankcard.pojo.req.BankCardUpdateReq;
import top.aiolife.bankcard.pojo.vo.BankCardVO;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.service.VideoCoverStorage;

@Service
@RequiredArgsConstructor
public class BankCardService {
    public static final String TAG_TYPE = "bank_card_tag";
    public static final String COVER_TYPE = "bank_card_face";
    private final BankCardMapper cardMapper;
    private final BankCardCrypto crypto;
    private final BankCardDictionaryGuard guard;
    private final BankCardDictionaryMapper dictionaryMapper;
    private final BankCardTagMapper tagMapper;
    private final BankCardTagRelMapper tagRelMapper;
    private final BankCardFileMapper fileMapper;
    private final IAttachmentMapper attachments;
    private final VideoCoverStorage storage;
    private final BankCardCoverTemplateMapper templateMapper;
    private final BankCardCoverTemplateService templates;

    public List<BankCardVO.Bank> banks() {
        return dictionaryMapper.selectBanks();
    }

    public List<BankCardVO.Tag> tags(long userId) {
        return tagMapper.selectTags(userId);
    }

    public List<BankCardVO> list(long userId) {
        return assemble(userId, null);
    }

    public BankCardVO detail(long userId, long id) {
        return assemble(userId, id).getFirst();
    }

    /** 单卡只读取本卡关联数据，列表按卡片分组，组装时不再逐条查库。 */
    private List<BankCardVO> assemble(long userId, Long cardId) {
        var cards = cardId == null ? cardMapper.list(userId) : List.of(cardMapper.owned(userId, cardId));
        if (cards.isEmpty()) {
            return List.of();
        }
        var bankMap = new HashMap<String, BankCardVO.Bank>();
        if (cardId == null) {
            banks().forEach(bank -> bankMap.put(bank.id(), bank));
        } else if (cards.getFirst().getBankId() != null) {
            var bank = dictionaryMapper.selectBank(cards.getFirst().getBankId());
            if (bank != null) {
                bankMap.put(bank.id(), bank);
            }
        }

        Map<Long, List<BankCardVO.Tag>> cardTags = new HashMap<>();
        for (var tag : tagRelMapper.selectBoundTags(userId, cardId)) {
            cardTags.computeIfAbsent(tag.cardId(), k -> new ArrayList<>())
                    .add(new BankCardVO.Tag(tag.id(), tag.name(), tag.color(), tag.isEnabled()));
        }
        Map<Long, List<String>> covers = new HashMap<>();
        for (var file : fileMapper.selectPrivateCovers(userId, cardId)) {
            covers.computeIfAbsent(file.bizId(), k -> new ArrayList<>()).add(file.id());
        }
        Map<Long, BankCardTemplateCover> templateCovers = new HashMap<>();
        if (cards.stream().anyMatch(card -> card.getCoverTemplateId() != null)) {
            templateMapper.selectUsedCovers(userId, cardId).forEach(cover -> templateCovers.put(cover.id(), cover));
        }
        return cards.stream()
                .map(card -> {
                    var vo = new BankCardVO();
                    BeanUtils.copyProperties(card, vo);
                    vo.setId(card.getId().toString());
                    if (card.getCardNoCiphertext() != null) {
                        vo.setCardNoFirst4(crypto.decrypt(card.getCardNoCiphertext(), userId, card.getId())
                                .substring(0, 4));
                    }
                    vo.setBankId(
                            card.getBankId() == null ? null : card.getBankId().toString());
                    var bank = bankMap.get(vo.getBankId());
                    vo.setBankName(
                            card.getBankId() == null
                                    ? card.getCustomBankName()
                                    : bank == null ? "银行配置不可用" : bank.name());
                    vo.setBankCode(bank == null ? "" : bank.code());
                    vo.setTags(cardTags.getOrDefault(card.getId(), List.of()));
                    vo.setCoverFileIds(covers.getOrDefault(card.getId(), List.of()));
                    vo.setCoverTemplateId(
                            card.getCoverTemplateId() == null
                                    ? null
                                    : card.getCoverTemplateId().toString());
                    var template = templateCovers.get(card.getCoverTemplateId());
                    if (template != null) {
                        vo.setCoverTemplateFileId(template.fileId());
                        vo.setCoverTemplatePublicUrl(
                                templates.publicUrl(template.contentHash(), template.contentType()));
                        vo.setCoverTemplateName(template.name());
                        vo.setCoverSourceUrl(template.sourceUrl());
                    }
                    return vo;
                })
                .toList();
    }

    public String reveal(long userId, long id) {
        var card = cardMapper.owned(userId, id);
        if (card.getCardNoCiphertext() == null) {
            throw new IllegalArgumentException("尚未填写卡号");
        }
        return crypto.decrypt(card.getCardNoCiphertext(), userId, id);
    }

    private void validateBank(Long bankId, BankCardEntity existing) {
        Long typeId = dictionaryMapper.selectBankTypeId(bankId);
        if (typeId == null) {
            throw new IllegalArgumentException("银行配置不存在");
        }
        guard.lockType(typeId);
        // 锁获取后重新读，禁止与管理员删除/停用操作竞争。
        Boolean enabled = dictionaryMapper.lockBankEnabled(bankId);
        if (enabled == null) {
            throw new IllegalArgumentException("银行配置不存在");
        }
        if (!enabled && (existing == null || !Objects.equals(existing.getBankId(), bankId))) {
            throw new IllegalArgumentException("该银行已停用，请选择其他银行");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public BankCardVO update(long userId, long id, BankCardUpdateReq request) {
        if (request.getTagIds() == null || request.getCoverFileIds() == null) {
            throw new IllegalArgumentException("编辑银行卡须提交标签和私人卡面列表，清空请传空数组");
        }
        var req = new BankCardReq();
        BeanUtils.copyProperties(request, req);
        return save(userId, id, req);
    }

    @Transactional(rollbackFor = Exception.class)
    public BankCardVO save(long userId, Long id, BankCardReq req) {
        guard.lockUser(userId);
        BankCardEntity existing = id == null ? null : cardMapper.owned(userId, id);
        String customBankName =
                req.getCustomBankName() == null ? null : req.getCustomBankName().strip();
        if (customBankName != null && customBankName.isEmpty()) {
            customBankName = null;
        }
        if ((req.getBankId() == null) == (customBankName == null)) {
            throw new IllegalArgumentException("请选择银行或填写银行名称，不能同时提交两者");
        }
        if (customBankName != null && customBankName.length() > 100) {
            throw new IllegalArgumentException("银行名称最多100个字符");
        }
        if (req.getBankId() != null) {
            validateBank(req.getBankId(), existing);
        }
        if ("debit".equals(req.getCardType())
                && (req.getCreditLimit() != null || req.getStatementDay() != null || req.getRepaymentDay() != null)) {
            throw new IllegalArgumentException("储蓄卡不能填写信用额度、账单日和还款日");
        }
        if ("credit".equals(req.getCardType()) && req.getBalance() != null) {
            throw new IllegalArgumentException("信用卡不能填写储蓄卡余额");
        }
        if (req.getOpenedDate() != null
                && req.getExpiryMonth() != null
                && req.getExpiryMonth()
                        .withDayOfMonth(req.getExpiryMonth().lengthOfMonth())
                        .isBefore(req.getOpenedDate())) {
            throw new IllegalArgumentException("有效期不能早于开卡日期");
        }
        if (req.getCoverSourceUrl() != null && !req.getCoverSourceUrl().isBlank()) {
            try {
                URI uri = URI.create(req.getCoverSourceUrl());
                if (!Set.of("https", "http").contains(uri.getScheme()) || uri.getHost() == null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("卡面出处须为完整网页地址");
            }
        }
        if (req.getCoverTemplateId() != null && !req.getCoverFileIds().isEmpty()) {
            throw new IllegalArgumentException("公共卡面与私人上传不能同时选择");
        }
        templates.validateSelection(
                existing == null ? null : existing.getCoverTemplateId(),
                req.getCoverTemplateId(),
                req.getBankId(),
                req.getCardType());
        var card = new BankCardEntity();
        BeanUtils.copyProperties(req, card);
        card.setCustomBankName(customBankName);
        card.setId(id == null ? IdWorker.getId() : id);
        card.setUserId(userId);
        card.setExpiryMonth(
                req.getExpiryMonth() == null ? null : req.getExpiryMonth().withDayOfMonth(1));
        if (req.getSortOrder() == null) {
            card.setSortOrder(existing == null ? 0 : existing.getSortOrder());
        }
        if (existing == null) {
            card.fillCreateCommonField(userId);
        } else {
            card.setCreateTime(existing.getCreateTime());
            card.setCreateUser(existing.getCreateUser());
            card.setIsDeleted(0);
            card.fillUpdateCommonField(userId);
        }
        if (req.getCardNo() != null && !req.getCardNo().isBlank()) {
            String number = crypto.normalize(req.getCardNo());
            card.setCardNoFingerprint(crypto.fingerprint(number, userId));
            if (cardMapper.duplicate(userId, card.getId(), card.getCardNoFingerprint())) {
                throw new IllegalArgumentException("该银行卡已添加");
            }
            card.setCardNoCiphertext(crypto.encrypt(number, userId, card.getId()));
            card.setCardNoLast4(number.substring(number.length() - 4));
        } else if (existing != null) {
            card.setCardNoCiphertext(existing.getCardNoCiphertext());
            card.setCardNoFingerprint(existing.getCardNoFingerprint());
            card.setCardNoLast4(existing.getCardNoLast4());
        }
        Set<Long> tagIds = new LinkedHashSet<>(req.getTagIds());
        Set<Long> oldTags = new HashSet<>(tagRelMapper.selectTagIds(card.getId(), userId));
        Map<Long, BankCardVO.Tag> allowedTags = new HashMap<>();
        tags(userId).forEach(t -> allowedTags.put(Long.valueOf(t.id()), t));
        for (Long tagId : tagIds) {
            var tag = allowedTags.get(tagId);
            if (tag == null || (!Integer.valueOf(1).equals(tag.isEnabled()) && !oldTags.contains(tagId))) {
                throw new IllegalArgumentException("标签不存在、已停用或不属于当前用户");
            }
        }
        if (req.getCoverFileIds().isEmpty()) {
            card.setCoverSourceUrl(null);
        }
        try {
            cardMapper.save(card, existing == null);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("该银行卡已添加");
        }
        tagRelMapper.deleteByCard(userId, card.getId());
        for (Long tagId : tagIds) {
            var relation = new BankCardTagRelEntity();
            relation.setUserId(userId);
            relation.setBankCardId(card.getId());
            relation.setTagId(tagId);
            relation.fillCreateCommonField(userId);
            tagRelMapper.insert(relation);
        }
        replaceCover(userId, card.getId(), req.getCoverFileIds());
        return detail(userId, card.getId());
    }

    private void replaceCover(long userId, long cardId, List<String> ids) {
        String fileId = ids.isEmpty() ? null : ids.getFirst();
        if (fileId != null) {
            var file = fileMapper.lockPrivateCover(fileId, userId);
            if (file == null || (file.bizId() != null && file.bizId() != cardId)) {
                throw new IllegalArgumentException("卡面文件不存在、已被使用或无权绑定");
            }
        }
        fileMapper.deletePrivateCoversExcept(userId, cardId, fileId);
        if (fileId != null) {
            storage.hold(attachments.selectWithObjectByKey(fileId).getStorageObjectId());
            fileMapper.bindPrivateCover(cardId, userId, fileId);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long userId, long id) {
        guard.lockUser(userId);
        var existing = cardMapper.owned(userId, id);
        templates.validateSelection(existing.getCoverTemplateId(), null, null, null);
        cardMapper.softDeleteOwned(userId, id);
        tagRelMapper.deleteByCard(userId, id);
        replaceCover(userId, id, List.of());
    }

    @Transactional(rollbackFor = Exception.class)
    public BankCardVO.Tag saveTag(long userId, Long id, BankCardTagReq req) {
        guard.lockUser(userId);
        if (id != null) {
            ownedTag(userId, id);
        }
        return writeTag(userId, id, req);
    }

    @Transactional(rollbackFor = Exception.class)
    public BankCardVO.Tag updateTag(long userId, long id, BankCardTagUpdateReq patch) {
        guard.lockUser(userId);
        var existing = ownedTag(userId, id);
        return writeTag(
                userId,
                id,
                new BankCardTagReq(
                        patch.getName() == null ? existing.name() : patch.getName(),
                        patch.hasField("color") ? patch.getColor() : existing.color(),
                        patch.getIsEnabled() == null ? existing.isEnabled() : patch.getIsEnabled()));
    }

    private BankCardVO.Tag ownedTag(long userId, long id) {
        return tags(userId).stream()
                .filter(tag -> tag.id().equals(Long.toString(id)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("标签不存在或无权修改"));
    }

    private BankCardVO.Tag writeTag(long userId, Long id, BankCardTagReq req) {
        String name = req.name().strip();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("请输入标签名称");
        }
        long duplicates = tagMapper.countDuplicate(userId, name, id == null ? 0L : id);
        if (duplicates > 0) {
            throw new IllegalArgumentException("标签名称已存在");
        }
        long tagId = id == null ? IdWorker.getId() : id;
        if (id == null) {
            var tag = new UserDictDataEntity();
            tag.setId(tagId);
            tag.setUserId(userId);
            tag.setDictType(TAG_TYPE);
            tag.setDictLabel(name);
            tag.setDictValue(Long.toString(tagId));
            tag.setColor(req.color());
            tag.setSortOrder(0);
            tag.setIsEnabled(req.isEnabled());
            tag.setIsDefault(0);
            tag.setIsReadonly(0);
            tag.fillCreateCommonField(userId);
            tagMapper.insert(tag);
        } else {
            if (tagMapper.updateTag(userId, tagId, name, req.color(), req.isEnabled()) != 1) {
                throw new IllegalArgumentException("标签不存在或无权修改");
            }
        }
        return new BankCardVO.Tag(Long.toString(tagId), name, req.color(), req.isEnabled());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTag(long userId, long id) {
        guard.lockUser(userId);
        if (tags(userId).stream().noneMatch(t -> t.id().equals(Long.toString(id)))) {
            throw new IllegalArgumentException("标签不存在或无权删除");
        }
        tagMapper.deleteTag(userId, id);
        tagRelMapper.deleteByTag(userId, id);
    }
}
