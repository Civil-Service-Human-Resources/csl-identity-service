package uk.gov.cabinetoffice.csl.service.client.identity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.MultiValueMap;
import uk.gov.cabinetoffice.csl.exception.InternalAuthErrorException;
import uk.gov.cabinetoffice.csl.service.auth2.OAuthToken;
import uk.gov.cabinetoffice.csl.service.client.IHttpClient;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdentityClientConfigTest {

    private static final String TOKEN_URL = "/oauth2/token";
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-11T10:00:00Z");

    @Mock
    private IHttpClient client;

    @Captor
    private ArgumentCaptor<RequestEntity<MultiValueMap<String, String>>> requestCaptor;

    private Clock clock;
    private IdentityClient identityClient;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        identityClient = new IdentityClient(client, clock);
        ReflectionTestUtils.setField(identityClient, "tokenUrl", TOKEN_URL);
    }

    @Test
    void getServiceToken_shouldPostFormEncodedClientCredentialsAndSetExpiry() {
        OAuthToken mockResponse = new OAuthToken();
        mockResponse.setAccessToken("access-token-123");
        mockResponse.setExpiresIn(3600);

        when(client.executeRequest(any(), eq(OAuthToken.class))).thenReturn(mockResponse);

        OAuthToken result = identityClient.getServiceToken();

        verify(client).executeRequest(requestCaptor.capture(), eq(OAuthToken.class));
        RequestEntity<MultiValueMap<String, String>> capturedRequest = requestCaptor.getValue();

        assertEquals(HttpMethod.POST, capturedRequest.getMethod());
        assertInstanceOf(RequestEntity.UriTemplateRequestEntity.class, capturedRequest);
        assertEquals(TOKEN_URL, ((RequestEntity.UriTemplateRequestEntity<?>) capturedRequest).getUriTemplate());

        assertEquals(MediaType.APPLICATION_FORM_URLENCODED, capturedRequest.getHeaders().getContentType());
        assertNotNull(capturedRequest.getBody());
        assertEquals("client_credentials", capturedRequest.getBody().getFirst("grant_type"));

        assertEquals("access-token-123", result.getAccessToken());
        assertEquals(LocalDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).plusSeconds(3600), result.getExpiryDateTime());
    }

    @Test
    void getServiceToken_shouldThrowInternalAuthErrorExceptionWhenResponseIsNull() {
        when(client.executeRequest(any(), eq(OAuthToken.class))).thenReturn(null);

        InternalAuthErrorException exception = assertThrows(
                InternalAuthErrorException.class,
                () -> identityClient.getServiceToken()
        );

        assertEquals("System error", exception.getMessage());
    }
}
