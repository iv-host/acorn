package com.acorn.allowance.config;

import java.io.IOException;
import java.util.Collection;
import java.util.Map;

import com.acorn.allowance.api.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ObjectMapper objectMapper,
            @Value("${allowance.security.roles-claim:realm_access.roles}") String rolesClaim,
            @Value("${allowance.security.parent-role:parent}") String parentRole,
            @Value("${allowance.security.child-role:child}") String childRole) throws Exception {
        AuthenticationEntryPoint entryPoint = (request, response, exception) ->
                writeError(response, objectMapper, 401, "unauthenticated", "Authentication is required.");
        AccessDeniedHandler deniedHandler = (request, response, exception) ->
                writeError(response, objectMapper, 403, "forbidden", "You are not allowed to perform this action.");

        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/v1/allowance")
                        .hasAnyAuthority("ROLE_" + parentRole, "ROLE_" + childRole)
                        .requestMatchers(HttpMethod.POST, "/v1/allowance/transactions")
                        .hasAuthority("ROLE_" + parentRole)
                        .requestMatchers(HttpMethod.PATCH, "/v1/allowance/transactions/*")
                        .hasAuthority("ROLE_" + parentRole)
                        .requestMatchers("/v1/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(
                                jwtAuthenticationConverter(rolesClaim, parentRole, childRole))));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(
            @Value("${allowance.security.issuer-uri}") String issuer,
            @Value("${allowance.security.jwk-set-uri}") String jwkSetUri,
            @Value("${allowance.security.audience}") String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        OAuth2TokenValidator<Jwt> issuerValidator = JwtValidators.createDefaultWithIssuer(issuer);
        OAuth2TokenValidator<Jwt> audienceValidator = token -> token.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Required audience is missing.", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuerValidator, audienceValidator));
        return decoder;
    }

    static Converter<Jwt, org.springframework.security.authentication.AbstractAuthenticationToken>
            jwtAuthenticationConverter(String rolesClaim, String parentRole, String childRole) {
        return jwt -> {
            Collection<GrantedAuthority> authorities = new java.util.ArrayList<>();
            Object roleValues = nestedClaim(jwt.getClaims(), rolesClaim);
            if (roleValues instanceof Collection<?> roles) {
                if (roles.contains(parentRole)) authorities.add(new SimpleGrantedAuthority("ROLE_" + parentRole));
                if (roles.contains(childRole)) authorities.add(new SimpleGrantedAuthority("ROLE_" + childRole));
            }
            return new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                    jwt, authorities, jwt.getSubject());
        };
    }

    private static Object nestedClaim(Map<String, Object> claims, String claimPath) {
        Object current = claims;
        for (String segment : claimPath.split("\\.")) {
            if (!(current instanceof Map<?, ?> values)) {
                return null;
            }
            current = values.get(segment);
        }
        return current;
    }

    private static void writeError(
            jakarta.servlet.http.HttpServletResponse response,
            ObjectMapper objectMapper,
            int status,
            String code,
            String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ApiError.of(code, message));
    }
}
