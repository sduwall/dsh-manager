package com.dsh.manager.domain.dto;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 用户列表查询条件：授权状态参数缺省/非法归一化为 all，合法值去空白并转小写。
 */
class UserQueryConditionTest {

    @Test
    void grantStatusDefaultsToAllWhenNull() {
        assertEquals("all", new UserQueryCondition().normalizedGrantStatus());
    }

    @Test
    void grantStatusTrimsAndLowercases() {
        UserQueryCondition condition = new UserQueryCondition();

        condition.setGrantStatus(" ACTIVE ");
        assertEquals("active", condition.normalizedGrantStatus());

        condition.setGrantStatus("EXPIRED");
        assertEquals("expired", condition.normalizedGrantStatus());
    }

    @Test
    void unknownGrantStatusFallsBackToAll() {
        UserQueryCondition condition = new UserQueryCondition();
        condition.setGrantStatus("whatever");
        assertEquals("all", condition.normalizedGrantStatus());

        condition.setGrantStatus("");
        assertEquals("all", condition.normalizedGrantStatus());
    }

    @Test
    void aggregateAndRoleStatusesAreAccepted() {
        for (String status : List.of("active", "expired", "active_all", "partial", "expired_all")) {
            UserQueryCondition condition = new UserQueryCondition();
            condition.setGrantStatus(status);
            assertEquals(status, condition.normalizedGrantStatus());
        }
    }
}
