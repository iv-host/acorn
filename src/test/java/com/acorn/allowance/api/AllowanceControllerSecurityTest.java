package com.acorn.allowance.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;

import com.acorn.allowance.config.SecurityConfig;
import com.acorn.allowance.config.FrontendController;
import com.acorn.allowance.domain.AllowanceSnapshot;
import com.acorn.allowance.domain.MutationResult;
import com.acorn.allowance.domain.TransactionRecord;
import com.acorn.allowance.service.AllowanceService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({AllowanceController.class, FrontendController.class})
@Import(SecurityConfig.class)
@org.springframework.test.context.TestPropertySource(properties = {
        "allowance.security.issuer-uri=http://localhost:8180/realms/allowance",
        "allowance.security.jwk-set-uri=http://localhost:8180/realms/allowance/protocol/openid-connect/certs",
        "allowance.security.audience=allowance-api",
        "allowance.security.client-id=allowance-web",
        "allowance.security.roles-claim=realm_access.roles",
        "allowance.security.parent-role=parent",
        "allowance.security.child-role=child"
})
class AllowanceControllerSecurityTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AllowanceService allowanceService;

    @MockBean
    private JwtDecoder jwtDecoder;

    @Test
    void permitsParentToReadAccount() throws Exception {
        when(allowanceService.read()).thenReturn(new AllowanceSnapshot(0, List.of()));

        mockMvc.perform(get("/v1/allowance")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_parent"))))
                .andExpect(status().isOk());

        verify(allowanceService).read();
    }

    @Test
    void permitsChildToReadAccountWithoutScopes() throws Exception {
        when(allowanceService.read()).thenReturn(new AllowanceSnapshot(0, List.of()));

        mockMvc.perform(get("/v1/allowance")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_child"))))
                .andExpect(status().isOk());

        verify(allowanceService).read();
    }

    @Test
    void forwardsTheApplicationRootToThePackagedFrontend() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("forward:/index.html"));
    }

    @Test
    void servesRuntimeOidcConfigWithoutCachingIt() throws Exception {
        mockMvc.perform(get("/runtime-config"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.authority").value("http://localhost:8180/realms/allowance"))
                .andExpect(jsonPath("$.clientId").value("allowance-web"))
                .andExpect(jsonPath("$.rolesClaim").value("realm_access.roles"))
                .andExpect(jsonPath("$.parentRole").value("parent"))
                .andExpect(jsonPath("$.childRole").value("child"));
    }

    @Test
    void deniesAccountReadWithoutRecognizedRoleEvenWhenScopesArePresent() throws Exception {
        mockMvc.perform(get("/v1/allowance")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_allowance:read"),
                                new SimpleGrantedAuthority("SCOPE_allowance:write"))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(allowanceService);
    }

    @Test
    void deniesMutationForChildEvenWhenWriteScopeIsPresent() throws Exception {
        mockMvc.perform(post("/v1/allowance/transactions")
                        .header("Idempotency-Key", "request-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":100,\"note\":\"Allowance\"}")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_allowance:write"),
                                new SimpleGrantedAuthority("ROLE_child"))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(allowanceService);
    }

    @Test
    void deniesMutationForCallerWithoutAnAccountRole() throws Exception {
        mockMvc.perform(post("/v1/allowance/transactions")
                        .header("Idempotency-Key", "request-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":100,\"note\":\"Allowance\"}")
                        .with(jwt()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(allowanceService);
    }

    @Test
    void permitsMutationForParentWithoutWriteScope() throws Exception {
        TransactionRecord transaction = new TransactionRecord(
                "transaction-1", 100, "Allowance", java.time.Instant.parse("2025-01-01T12:00:00Z"));
        when(allowanceService.create(eq("user"), eq("request-1"), eq(100L), eq("Allowance")))
                .thenReturn(new MutationResult(201, 100, transaction));

        mockMvc.perform(post("/v1/allowance/transactions")
                        .header("Idempotency-Key", "request-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":100,\"note\":\"Allowance\"}")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_parent"))))
                .andExpect(status().isCreated());

        verify(allowanceService).create(eq("user"), eq("request-1"), eq(100L), eq("Allowance"));
    }
}
