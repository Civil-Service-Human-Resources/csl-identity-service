package uk.gov.cabinetoffice.csl.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import uk.gov.cabinetoffice.csl.domain.Identity;
import uk.gov.cabinetoffice.csl.domain.Role;
import uk.gov.cabinetoffice.csl.dto.IdentityDetails;

import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.flyway.locations=classpath:db/migration/h2"
})
class RegisteredClientRepositorySqlTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private CacheManager cacheManager;

    private RegisteredClient insertAndFetchTestClient() {
        jdbcTemplate.execute("""
                INSERT INTO oauth2_registered_client
                (
                    id,
                    client_id,
                    client_id_issued_at,
                    client_secret,
                    client_secret_expires_at,
                    client_name,
                    client_authentication_methods,
                    authorization_grant_types,
                    redirect_uris,
                    post_logout_redirect_uris,
                    scopes,
                    client_settings,
                    token_settings
                )
                VALUES
                (
                    'id-value',
                    'client_id-value',
                    CURRENT_TIMESTAMP,
                    'client_secret-value',
                    NULL,
                    'lpg-ui',
                    'client_secret_jwt,client_secret_basic,client_secret_post',
                    'refresh_token,client_credentials,password,authorization_code,urn:ietf:params:oauth:grant-type:jwt-bearer',
                    'http://localhost:3001/authenticate',
                    'http://localhost:3001/authenticate',
                    'read,openid,write',
                    '{"@class":"java.util.Collections$UnmodifiableMap","settings.client.require-proof-key":false,"settings.client.require-authorization-consent":false}',
                    '{"@class":"java.util.Collections$UnmodifiableMap","settings.token.reuse-refresh-tokens":true,"settings.token.id-token-signature-algorithm":["org.springframework.security.oauth2.jose.jws.SignatureAlgorithm","RS256"],"settings.token.access-token-time-to-live":["java.time.Duration",43200.000000000],"settings.token.access-token-format":{"@class":"org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat","value":"self-contained"},"settings.token.refresh-token-time-to-live":["java.time.Duration",86400.000000000],"settings.token.authorization-code-time-to-live":["java.time.Duration",600.000000000],"settings.token.device-code-time-to-live":["java.time.Duration",600.000000000]}'
                )
                """);

        JdbcRegisteredClientRepository repository = new JdbcRegisteredClientRepository(jdbcTemplate);
        return repository.findByClientId("client_id-value");
    }

    @Test
    void findByClientId_shouldDeserializeInsertedRegisteredClientRow() {
        RegisteredClient client = insertAndFetchTestClient();

        assertNotNull(client);
        assertEquals("id-value", client.getId());
        assertEquals("client_id-value", client.getClientId());
        assertEquals("client_secret-value", client.getClientSecret());
        assertEquals("lpg-ui", client.getClientName());

        assertTrue(client.getClientAuthenticationMethods().containsAll(Set.of(
                ClientAuthenticationMethod.CLIENT_SECRET_JWT,
                ClientAuthenticationMethod.CLIENT_SECRET_BASIC,
                ClientAuthenticationMethod.CLIENT_SECRET_POST
        )));

        assertTrue(client.getAuthorizationGrantTypes().containsAll(Set.of(
                AuthorizationGrantType.REFRESH_TOKEN,
                AuthorizationGrantType.CLIENT_CREDENTIALS,
                AuthorizationGrantType.AUTHORIZATION_CODE,
                AuthorizationGrantType.JWT_BEARER,
                new AuthorizationGrantType("password")
        )));

        assertEquals(Set.of("http://localhost:3001/authenticate"), client.getRedirectUris());
        assertEquals(Set.of("http://localhost:3001/authenticate"), client.getPostLogoutRedirectUris());
        assertEquals(Set.of("read", "openid", "write"), client.getScopes());

        assertFalse(client.getClientSettings().isRequireProofKey());
        assertFalse(client.getClientSettings().isRequireAuthorizationConsent());

        assertTrue(client.getTokenSettings().isReuseRefreshTokens());
        assertEquals(SignatureAlgorithm.RS256, client.getTokenSettings().getIdTokenSignatureAlgorithm());
        assertEquals(Duration.ofSeconds(43200), client.getTokenSettings().getAccessTokenTimeToLive());
        assertEquals(OAuth2TokenFormat.SELF_CONTAINED, client.getTokenSettings().getAccessTokenFormat());
        assertEquals(Duration.ofSeconds(86400), client.getTokenSettings().getRefreshTokenTimeToLive());
        assertEquals(Duration.ofSeconds(600), client.getTokenSettings().getAuthorizationCodeTimeToLive());
        assertEquals(Duration.ofSeconds(600), client.getTokenSettings().getDeviceCodeTimeToLive());
    }

    @Test
    void authorizationConsentService_shouldSaveFindAndRemoveConsent() {
        RegisteredClient client = insertAndFetchTestClient();
        JdbcOAuth2AuthorizationConsentService consentService =
                new JdbcOAuth2AuthorizationConsentService(jdbcTemplate, new JdbcRegisteredClientRepository(jdbcTemplate));

        OAuth2AuthorizationConsent consent = OAuth2AuthorizationConsent.withId(client.getId(), "user-uid-123")
                .scope("openid")
                .scope("read")
                .build();

        consentService.save(consent);

        OAuth2AuthorizationConsent loaded = consentService.findById(client.getId(), "user-uid-123");
        assertNotNull(loaded);
        assertEquals(client.getId(), loaded.getRegisteredClientId());
        assertEquals("user-uid-123", loaded.getPrincipalName());
        assertEquals(Set.of("openid", "read"), loaded.getScopes());

        consentService.remove(loaded);
        assertNull(consentService.findById(client.getId(), "user-uid-123"));
    }

    @Test
    void authorizationService_shouldSaveAndDeserializeIdentityDetailsPrincipalAcrossTokens() {
        RegisteredClient client = insertAndFetchTestClient();
        JdbcRegisteredClientRepository clientRepository = new JdbcRegisteredClientRepository(jdbcTemplate);

        SecurityConfig securityConfig = new SecurityConfig(null, null, null, null);
        OAuth2AuthorizationService authorizationService =
                securityConfig.authorizationService(jdbcTemplate, clientRepository);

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

        Instant now = Instant.now();
        OAuth2AuthorizationCode authCode = new OAuth2AuthorizationCode(
                "auth-code-123",
                now,
                now.plusSeconds(600)
        );
        OAuth2AccessToken accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "access-token-123",
                now,
                now.plusSeconds(3600),
                Set.of("openid", "read")
        );
        String authorizationId = UUID.randomUUID().toString();
        OAuth2Authorization authorization = OAuth2Authorization.withRegisteredClient(client)
                .id(authorizationId)
                .principalName("user-uid-123")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizedScopes(Set.of("openid", "read"))
                .attribute(Principal.class.getName(), principal)
                .attribute(OAuth2ParameterNames.STATE, "state-xyz")
                .token(authCode)
                .accessToken(accessToken)
                .build();
        authorizationService.save(authorization);
        OAuth2Authorization loadedByCode = authorizationService.findByToken(
                "auth-code-123",
                new OAuth2TokenType(OAuth2ParameterNames.CODE)
        );
        assertNotNull(loadedByCode);
        assertEquals(authorizationId, loadedByCode.getId());
        assertEquals("state-xyz", loadedByCode.getAttribute(OAuth2ParameterNames.STATE));
        Authentication restoredPrincipal = loadedByCode.getAttribute(Principal.class.getName());
        assertNotNull(restoredPrincipal);
        assertInstanceOf(IdentityDetails.class, restoredPrincipal.getPrincipal());
        IdentityDetails restoredDetails = (IdentityDetails) restoredPrincipal.getPrincipal();
        assertEquals("learner@cabinetoffice.gov.uk", restoredDetails.getIdentity().getEmail());
        OAuth2Authorization loadedByAccessToken = authorizationService.findByToken(
                "access-token-123",
                OAuth2TokenType.ACCESS_TOKEN
        );
        assertNotNull(loadedByAccessToken);
        assertEquals(authorizationId, loadedByAccessToken.getId());
        authorizationService.remove(loadedByAccessToken);
        assertNull(authorizationService.findById(authorizationId));
    }
}
