package top.aiolife.record.service;

import org.springframework.data.util.Pair;
import top.aiolife.sso.pojo.entity.UserEntity;

public interface ILeetcodeService {
    /** 返回当天是否通过每日一题及题目链接。 */
    Pair<Boolean, String> checkToday(UserEntity userEntity);

    Integer getTodaySubmissionCount(String leetcodeAcct);
}
