package top.aiolife.record.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.tag.service.TagUsage;

@Component
@RequiredArgsConstructor
public class ExpenseTagUsage implements TagUsage {
    public static final String BUSINESS = "expense";
    private final IExpenseMapper expenses;

    @Override
    public String business() {
        return BUSINESS;
    }

    @Override
    public boolean inUse(long userId, long tagId) {
        return expenses.usesTag(userId, tagId);
    }
}
