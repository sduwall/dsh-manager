package com.dsh.oidc;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.config.OidcTtlProvider;
import com.dsh.oidc.store.KeyManager;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.web.OidcException;
import com.dsh.oidc.web.OidcSupport;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 登录准入：桌面客户端没有管理员概念，只有普通用户能通过客户端登录使用。 */
class OidcClientPolicyTest {

    private static final String CONSOLE = "dsh-manager-console";
    private static final String DESKTOP = "wall-harness-desk";

    private final OidcProperties properties = new OidcProperties();
    private final OidcRepository repository = mock(OidcRepository.class);
    private final OidcSupport support = new OidcSupport(properties, repository, mock(KeyManager.class),
            new OidcTtlProvider(null, properties));

    @Test
    void consoleClientIsRecognised() {
        assertTrue(support.isConsoleClient(CONSOLE));
        assertFalse(support.isConsoleClient(DESKTOP));
        assertFalse(support.isConsoleClient(null));
        assertFalse(support.isConsoleClient(""));
    }

    @Test
    void adminAccountCannotLoginDesktopClient() {
        when(repository.listRolesBySub("u-admin")).thenReturn(List.of("ADMIN", "USER"));
        OidcException ex = assertThrows(OidcException.class,
                () -> support.assertClientLoginAllowed(DESKTOP, "u-admin"));
        assertEquals("access_denied", ex.getError());
        assertEquals(403, ex.getStatus());
    }

    @Test
    void normalUserCanLoginDesktopClient() {
        when(repository.listRolesBySub("u-user")).thenReturn(List.of("USER"));
        assertDoesNotThrow(() -> support.assertClientLoginAllowed(DESKTOP, "u-user"));
        assertDoesNotThrow(() -> support.assertClientLoginAllowed(DESKTOP, List.of("USER")));
    }

    @Test
    void adminAccountCanStillLoginConsole() {
        when(repository.listRolesBySub("u-admin")).thenReturn(List.of("ADMIN"));
        assertDoesNotThrow(() -> support.assertClientLoginAllowed(CONSOLE, "u-admin"));
        assertDoesNotThrow(() -> support.assertClientLoginAllowed(CONSOLE, List.of("ADMIN")));
    }

    /** 管控端 client 与「禁止登录客户端的角色」都可配置，变更无需改代码。 */
    @Test
    void clientsAndRolesAreConfigurable() {
        properties.setConsoleClientIds("console-a,console-b");
        properties.setConsoleOnlyRoles("OPS,ADMIN");
        assertTrue(support.isConsoleClient("console-b"));
        assertFalse(support.isConsoleClient(CONSOLE));

        OidcException ex = assertThrows(OidcException.class,
                () -> support.assertClientLoginAllowed(DESKTOP, List.of("OPS")));
        assertEquals("access_denied", ex.getError());
        assertDoesNotThrow(() -> support.assertClientLoginAllowed("console-a", List.of("OPS")));
        assertDoesNotThrow(() -> support.assertClientLoginAllowed(DESKTOP, List.of("USER")));
    }
}
