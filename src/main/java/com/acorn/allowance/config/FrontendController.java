package com.acorn.allowance.config;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class FrontendController {
    private final FrontendRuntimeConfig runtimeConfig;

    public FrontendController(
            @Value("${allowance.security.issuer-uri}") String authority,
            @Value("${allowance.security.client-id}") String clientId,
            @Value("${allowance.security.roles-claim}") String rolesClaim,
            @Value("${allowance.security.parent-role}") String parentRole,
            @Value("${allowance.security.child-role}") String childRole) {
        validate(authority, clientId, rolesClaim, parentRole, childRole);
        this.runtimeConfig = new FrontendRuntimeConfig(authority, clientId, rolesClaim, parentRole, childRole);
    }

    @GetMapping({"/", "/auth/callback"})
    public String application() {
        return "forward:/index.html";
    }

    @GetMapping(value = "/runtime-config", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<FrontendRuntimeConfig> runtimeConfig() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(runtimeConfig);
    }

    private static void validate(
            String authority, String clientId, String rolesClaim, String parentRole, String childRole) {
        URI issuer;
        try {
            issuer = URI.create(authority);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("ALLOWANCE_OIDC_ISSUER_URI must be an absolute HTTP or HTTPS URL.", exception);
        }
        if (!issuer.isAbsolute()
                || issuer.getHost() == null
                || !("http".equalsIgnoreCase(issuer.getScheme()) || "https".equalsIgnoreCase(issuer.getScheme()))) {
            throw new IllegalStateException("ALLOWANCE_OIDC_ISSUER_URI must be an absolute HTTP or HTTPS URL.");
        }
        if (!authority.equals(authority.trim())
                || issuer.getUserInfo() != null
                || issuer.getQuery() != null
                || issuer.getFragment() != null) {
            throw new IllegalStateException(
                    "ALLOWANCE_OIDC_ISSUER_URI must be an absolute HTTP or HTTPS URL without credentials, query, or fragment.");
        }
        if (clientId.isBlank() || !clientId.equals(clientId.trim())) {
            throw new IllegalStateException("ALLOWANCE_OIDC_CLIENT_ID is required.");
        }
        if (rolesClaim.isBlank() || !rolesClaim.equals(rolesClaim.trim())
                || java.util.Arrays.stream(rolesClaim.split("\\.", -1)).anyMatch(String::isBlank)) {
            throw new IllegalStateException("ALLOWANCE_OIDC_ROLES_CLAIM must be a non-empty dotted claim path.");
        }
        if (parentRole.isBlank() || childRole.isBlank()
                || !parentRole.equals(parentRole.trim()) || !childRole.equals(childRole.trim())
                || parentRole.equals(childRole)) {
            throw new IllegalStateException("ALLOWANCE_OIDC_PARENT_ROLE and ALLOWANCE_OIDC_CHILD_ROLE are required.");
        }
    }

    public record FrontendRuntimeConfig(
            String authority, String clientId, String rolesClaim, String parentRole, String childRole) {}
}
