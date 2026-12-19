package uk.gov.cabinetoffice.csl.config;

import jakarta.servlet.Filter;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import uk.gov.cabinetoffice.csl.config.FrontendAssets.AssetCdnService;
import uk.gov.cabinetoffice.csl.domain.Identity;
import uk.gov.cabinetoffice.csl.domain.Role;
import uk.gov.cabinetoffice.csl.dto.IdentityDetails;
import uk.gov.cabinetoffice.csl.filter.MaintenancePageFilter;
import uk.gov.cabinetoffice.csl.handler.CustomAuthenticationFailureHandler;
import uk.gov.cabinetoffice.csl.handler.CustomAuthenticationSuccessHandler;
import uk.gov.cabinetoffice.csl.handler.CustomCookieAndAuth2TokenClearingLogoutHandler;
import uk.gov.cabinetoffice.csl.handler.CustomLogoutSuccessHandler;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(
        controllers = SecurityConfigTest.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = Filter.class)
)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "management.endpoints.web.base-path=/manage"
})
class SecurityConfigTest {

    private static final Set<String> REGISTERED_SCOPES = Set.of("read", "openid", "write");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SecurityConfig securityConfig;

    @MockitoBean
    private CustomAuthenticationSuccessHandler customAuthenticationSuccessHandler;

    @MockitoBean
    private CustomAuthenticationFailureHandler customAuthenticationFailureHandler;

    @MockitoBean
    private CustomLogoutSuccessHandler customLogoutSuccessHandler;

    @MockitoBean
    private CustomCookieAndAuth2TokenClearingLogoutHandler customCookieAndAuth2TokenClearingLogoutHandler;

    @MockitoBean
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private CacheManager cacheManager;

    @MockitoBean
    private AssetCdnService assetCdnService;

    @MockitoBean
    private MaintenancePageFilter maintenancePageFilter;

    // --- Filter Chain Tests ---
    @Test
    void actuatorEndpoints_shouldBeAccessibleWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/manage/health")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(redirectedUrl(null));

        mockMvc.perform(get("/manage/info")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(redirectedUrl(null));
    }

    @Test
    void publicEndpoints_shouldBeAccessibleWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/cookies")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(redirectedUrl(null));

        mockMvc.perform(get("/login")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(redirectedUrl(null));
    }

    @Test
    void protectedEndpoint_shouldRedirectHtmlRequestsToLoginWhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/protected")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void protectedEndpoint_shouldAllowAuthenticatedUser() throws Exception {
        mockMvc.perform(get("/protected")
                        .with(user("learner@domain.com"))
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(redirectedUrl(null));
    }

    @Test
    void logoutEndpoint_shouldInvokeCustomLogoutHandlersAndRedirect() throws Exception {
        mockMvc.perform(get("/logout")
                        .with(user("learner@domain.com")))
                .andExpect(status().isOk());

        verify(customCookieAndAuth2TokenClearingLogoutHandler, times(1)).logout(any(), any(), any());
        verify(customLogoutSuccessHandler, times(1)).onLogoutSuccess(any(), any(), any());
    }

    @Test
    void oidcDiscoveryEndpoint_shouldBeHandledByAuthorizationServerFilterChain() throws Exception {
        mockMvc.perform(get("/.well-known/openid-configuration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorization_endpoint").exists())
                .andExpect(jsonPath("$.token_endpoint").exists());
    }

    // --- Token Customizer Tests ---
    @Test
    void tokenCustomizer_shouldPopulateUserClaimsAndAuthorizedScopesForPasswordPrincipal() {
        OAuth2TokenCustomizer<JwtEncodingContext> customizer = securityConfig.tokenCustomizer();

        Role learnerRole = new Role(1L, "LEARNER", "Learner role");
        Identity identity = new Identity(
                "user-uid-123",
                "learner@cabinetoffice.gov.uk",
                "hashed-pw",
                true,
                false,
                Set.of(learnerRole),
                LocalDateTime.now(),
                false,
                0
        );
        IdentityDetails identityDetails = new IdentityDetails(identity);

        Authentication principal = new UsernamePasswordAuthenticationToken(
                identityDetails,
                null,
                List.of(new SimpleGrantedAuthority("LEARNER"))
        );

        RegisteredClient client = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId("csl-frontend")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost:3001/callback")
                .scope("read")
                .scope("openid")
                .scope("write")
                .build();

        Set<String> authorizedScopes = Set.of("read", "openid", "write");

        JwsHeader.Builder headersBuilder = JwsHeader.with(MacAlgorithm.HS256);
        JwtClaimsSet.Builder claimsBuilder = JwtClaimsSet.builder()
                .audience(List.of("initial-audience"));

        JwtEncodingContext context = JwtEncodingContext.with(headersBuilder, claimsBuilder)
                .principal(principal)
                .registeredClient(client)
                .authorizedScopes(authorizedScopes)
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .build();

        customizer.customize(context);

        JwsHeader header = headersBuilder.build();
        JwtClaimsSet claims = claimsBuilder.build();

        assertEquals(MacAlgorithm.HS256, header.getAlgorithm());
        assertEquals("JWT", header.getType());
        assertEquals("csl-frontend", claims.getClaimAsString("client_id"));
        assertNotNull(claims.getId());
        assertEquals(REGISTERED_SCOPES, claims.getClaim("scopes"));
        assertEquals(authorizedScopes, claims.getClaim("scope"));
        assertEquals("user-uid-123", claims.getClaimAsString("user_name"));
        assertEquals("learner@cabinetoffice.gov.uk", claims.getClaimAsString("email"));
        assertEquals(Set.of("LEARNER"), claims.getClaim("authorities"));
        assertNull(claims.getAudience(), "Audience claim should be removed");
    }

    @Test
    void tokenCustomizer_shouldUseSubsetOfAuthorizedScopesWhenProvided() {
        OAuth2TokenCustomizer<JwtEncodingContext> customizer = securityConfig.tokenCustomizer();
        RegisteredClient client = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId("csl-frontend")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost:3001/callback")
                .scope("read")
                .scope("openid")
                .scope("write")
                .build();
        Set<String> subsetAuthorizedScopes = Set.of("read", "write");
        Authentication principal = new UsernamePasswordAuthenticationToken(
                "user-uid-123",
                null,
                List.of(new SimpleGrantedAuthority("LEARNER"))
        );
        JwsHeader.Builder headersBuilder = JwsHeader.with(MacAlgorithm.HS256);
        JwtClaimsSet.Builder claimsBuilder = JwtClaimsSet.builder();
        JwtEncodingContext context = JwtEncodingContext.with(headersBuilder, claimsBuilder)
                .principal(principal)
                .registeredClient(client)
                .authorizedScopes(subsetAuthorizedScopes)
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .build();
        customizer.customize(context);
        JwtClaimsSet claims = claimsBuilder.build();
        assertEquals(REGISTERED_SCOPES, claims.getClaim("scopes"));
        assertEquals(subsetAuthorizedScopes, claims.getClaim("scope"));
        assertNull(claims.getClaim("email"));
    }

    @Test
    void tokenCustomizer_shouldFallbackToClientScopesWhenAuthorizedScopesIsEmpty() {
        OAuth2TokenCustomizer<JwtEncodingContext> customizer = securityConfig.tokenCustomizer();
        RegisteredClient client = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId("backend-service")
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("read")
                .scope("openid")
                .scope("write")
                .build();
        OAuth2ClientAuthenticationToken clientPrincipal = mock(OAuth2ClientAuthenticationToken.class);
        when(clientPrincipal.getName()).thenReturn("backend-service");
        JwsHeader.Builder headersBuilder = JwsHeader.with(MacAlgorithm.HS256);
        JwtClaimsSet.Builder claimsBuilder = JwtClaimsSet.builder();
        JwtEncodingContext context = JwtEncodingContext.with(headersBuilder, claimsBuilder)
                .principal(clientPrincipal)
                .registeredClient(client)
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .build();
        customizer.customize(context);
        JwtClaimsSet claims = claimsBuilder.build();
        assertEquals("backend-service", claims.getClaimAsString("client_id"));
        assertEquals("backend-service", claims.getClaimAsString("user_name"));
        assertEquals(REGISTERED_SCOPES, claims.getClaim("scopes"));
        assertEquals(REGISTERED_SCOPES, claims.getClaim("scope"));
        assertEquals(Set.of("CLIENT"), claims.getClaim("authorities"));
        assertNull(claims.getClaim("email"));
    }

    @Test
    void tokenCustomizer_shouldNotModifyIdToken() {
        OAuth2TokenCustomizer<JwtEncodingContext> customizer = securityConfig.tokenCustomizer();
        JwsHeader.Builder headersBuilder = JwsHeader.with(MacAlgorithm.HS256);
        JwtClaimsSet.Builder claimsBuilder = JwtClaimsSet.builder().subject("user-123");
        JwtEncodingContext context = JwtEncodingContext.with(headersBuilder, claimsBuilder)
                .tokenType(new OAuth2TokenType("id_token"))
                .build();
        customizer.customize(context);
        JwtClaimsSet claims = claimsBuilder.build();
        assertNull(claims.getClaim("client_id"));
        assertNull(claims.getClaim("authorities"));
        assertNull(claims.getClaim("scope"));
        assertNull(claims.getClaim("scopes"));
    }

    // --- Infrastructure Beans Tests ---
    @Test
    void infrastructureBeans_shouldBeCreatedWithoutErrors() {
        RegisteredClientRepository clientRepo = securityConfig.registeredClientRepository(jdbcTemplate);
        assertNotNull(clientRepo);
        OAuth2AuthorizationService authService = securityConfig.authorizationService(jdbcTemplate, clientRepo);
        assertNotNull(authService);
        OAuth2AuthorizationConsentService consentService =
                securityConfig.authorizationConsentService(jdbcTemplate, clientRepo);
        assertNotNull(consentService);
        AuthorizationServerSettings settings = securityConfig.authorizationServerSettings();
        assertNotNull(settings);
        assertEquals("/oauth2/token", settings.getTokenEndpoint());
        assertEquals("/oauth2/authorize", settings.getAuthorizationEndpoint());
    }

    @Test
    void protectedApiEndpoint_shouldReturn401UnauthorizedForJsonRequestsWhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/protected").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(redirectedUrl(null));
    }

    @Test
    void postRequestWithoutCsrfToken_shouldReturn403Forbidden() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", "learner@domain.com")
                        .param("password", "Password123"))
                .andExpect(status().isForbidden());
    }

    @Test
    void postRequestWithCsrfToken_shouldPassCsrfFilter() throws Exception {
        mockMvc.perform(post("/protected")
                        .with(user("learner@domain.com"))
                        .with(csrf()))
                .andExpect(status().isOk());
    }
}
