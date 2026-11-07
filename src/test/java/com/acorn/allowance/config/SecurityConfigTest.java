package com.acorn.allowance.config;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class SecurityConfigTest {
    @Test
    void mapsConfiguredRealmRolesWithoutMappingOAuthScopes() {
        Jwt token = Jwt.withTokenValue("signed-token")
                .header("alg", "RS256")
                .subject("parent-user")
                .claim("scope", "allowance:read allowance:write")
                .claim("realm_access", Map.of("roles", List.of("parent", "child")))
                .build();

        Collection<GrantedAuthority> authorities =
                SecurityConfig.jwtAuthenticationConverter("realm_access.roles", "parent", "child")
                        .convert(token).getAuthorities();

        assertTrue(authorities.stream().anyMatch(a -> a.getAuthority().equals("ROLE_parent")));
        assertTrue(authorities.stream().anyMatch(a -> a.getAuthority().equals("ROLE_child")));
        assertTrue(authorities.stream().noneMatch(a -> a.getAuthority().startsWith("SCOPE_")));
    }

    @Test
    void doesNotInventParentRoleForChildToken() {
        Jwt token = Jwt.withTokenValue("signed-token")
                .header("alg", "RS256")
                .subject("child-user")
                .claim("scope", "allowance:read allowance:write")
                .claim("realm_access", Map.of("roles", List.of("child")))
                .build();

        Collection<GrantedAuthority> authorities =
                SecurityConfig.jwtAuthenticationConverter("realm_access.roles", "parent", "child")
                        .convert(token).getAuthorities();

        assertTrue(authorities.stream().noneMatch(a -> a.getAuthority().equals("ROLE_parent")));
        assertTrue(authorities.stream().anyMatch(a -> a.getAuthority().equals("ROLE_child")));
    }

    @Test
    void mapsOnlyConfiguredRoles() {
        Jwt token = Jwt.withTokenValue("signed-token")
                .header("alg", "RS256")
                .subject("other-user")
                .claim("realm_access", Map.of("roles", List.of("parent")))
                .build();

        Collection<GrantedAuthority> authorities =
                SecurityConfig.jwtAuthenticationConverter("realm_access.roles", "family-manager", "young-member")
                        .convert(token).getAuthorities();

        assertTrue(authorities.isEmpty());
    }
}
