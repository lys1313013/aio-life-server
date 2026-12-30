package top.aiolife.sso.query;

import jakarta.validation.Validation;
import java.util.Set;
import org.junit.jupiter.api.Test;
import top.aiolife.sso.pojo.entity.ApiKeyEntity;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.sso.service.IApiKeyService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QueryIncomeAccessTest {
    @Test
    void 月收入只为有效凭据的所属账号签发查询角色() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertTrue(factory.getValidator()
                    .validate(new QueryAccessModels.CheckTokenRequest("income_month"))
                    .isEmpty());
            assertTrue(factory.getValidator()
                    .validate(new QueryAccessModels.CheckTokenRequest("model_overview"))
                    .isEmpty());
            assertFalse(factory.getValidator()
                    .validate(new QueryAccessModels.CheckTokenRequest("income_admin"))
                    .isEmpty());
        }
        var props = new QueryAccessProperties();
        props.setEnabled(true);
        props.setServiceKey("fixture-service-key-at-least-32-characters");
        var accounts = mock(AccountStatusGuard.class);
        var keys = mock(IApiKeyService.class);
        when(accounts.isActive(101L)).thenReturn(true);
        var key = new ApiKeyEntity();
        key.setUserId(101L);
        when(keys.getByApiKey("ak-fixture")).thenReturn(key);
        var service = new QueryAccessService(props, mock(QueryGrantStore.class), accounts, keys);
        var decision = service.checkToken(props.getServiceKey(), 101L, "ak-fixture", true, "income_month");
        assertEquals("ai_income_reader", decision.role());
        assertTrue(decision.scopes().contains("income.read"));
        var overview = service.checkToken(props.getServiceKey(), 101L, "ak-fixture", true, "model_overview");
        assertEquals("ai_query_model_overview", overview.role());
        assertEquals(
                Set.of(
                        "time.read",
                        "exercise.read",
                        "reading.read",
                        "movie.read",
                        "video.read",
                        "income.read",
                        "event.read"),
                overview.scopes());
        verify(keys, times(2)).getByApiKey("ak-fixture"); // 单模型与总览各一次
        assertThrows(
                RuntimeException.class,
                () -> service.checkToken("wrong-key", 101L, "ak-fixture", true, "model_overview"));
        key.setUserId(102L);
        assertThrows(
                RuntimeException.class,
                () -> service.checkToken(props.getServiceKey(), 101L, "ak-fixture", true, "model_overview"));
        assertThrows(
                RuntimeException.class,
                () -> service.checkToken(props.getServiceKey(), 101L, "ak-fixture", true, "income_month"));
        key.setUserId(101L);
        when(accounts.isActive(101L)).thenReturn(false);
        assertThrows(
                RuntimeException.class,
                () -> service.checkToken(props.getServiceKey(), 101L, "ak-fixture", true, "income_month"));
    }
}
