package uk.gov.cabinetoffice.csl.service.client.identity;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.RequestEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import uk.gov.cabinetoffice.csl.service.client.IHttpClient;
import uk.gov.cabinetoffice.csl.service.auth2.OAuthToken;
import uk.gov.cabinetoffice.csl.exception.InternalAuthErrorException;

import java.time.Clock;

import static java.time.LocalDateTime.now;
import static org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED;

@Component
@Slf4j
public class IdentityClient implements IIdentityClient {

    private final IHttpClient client;
    private final Clock clock;

    @Value("${oauth2.tokenUrl}")
    private String tokenUrl;

    public IdentityClient(@Qualifier("identityHttpClient") IHttpClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    @Override
    @Cacheable("serviceToken")
    public OAuthToken getServiceToken() {
        log.debug("Getting service token from identity service");
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("grant_type", "client_credentials");
        RequestEntity<MultiValueMap<String, String>> request = RequestEntity
                .post(tokenUrl)
                .contentType(APPLICATION_FORM_URLENCODED)
                .body(body);
        OAuthToken oAuthToken = client.executeRequest(request, OAuthToken.class);
        if (oAuthToken == null) {
            log.error("Service token response was null");
            throw new InternalAuthErrorException("System error");
        }
        oAuthToken.setExpiryDateTime(now(clock).plusSeconds(oAuthToken.getExpiresIn()));
        return oAuthToken;
    }

    @Override
    @CacheEvict(value = "serviceToken", allEntries = true)
    public void evictServiceTokenFromCache() {
        log.info("Service token is removed from the cache.");
    }
}
