package uk.gov.cabinetoffice.csl.service.client.csrs;

import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import uk.gov.cabinetoffice.csl.service.auth2.RestTemplateOAuthInterceptor;
import uk.gov.cabinetoffice.csl.service.client.IHttpClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CivilServantRegistryClientConfigTest {

    @Test
    void civilServantRegistryClient_shouldConfigureBaseUrlAndOAuthInterceptor() {
        RestTemplateOAuthInterceptor interceptor =
                mock(RestTemplateOAuthInterceptor.class, withSettings().defaultAnswer(Answers.CALLS_REAL_METHODS));
        doAnswer(invocation -> {
            HttpRequest req = invocation.getArgument(0);
            req.getHeaders().setBearerAuth("mocked-bearer-token");
            byte[] body = invocation.getArgument(1);
            ClientHttpRequestExecution execution = invocation.getArgument(2);
            return execution.execute(req, body);
        }).when(interceptor).intercept(any(), any(), any());

        CivilServantRegistryClientConfig config = new CivilServantRegistryClientConfig(interceptor);
        ReflectionTestUtils.setField(config, "civilServantRegistryBaseUrl", "http://csrs-service.local");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        IHttpClient client = config.civilServantRegistryClient(builder);

        mockServer.expect(requestTo("http://csrs-service.local/domains"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"_embedded\":{\"domains\":[]}}", MediaType.APPLICATION_JSON));

        String response = client.executeRequest(RequestEntity.get("/domains").build(), String.class);

        assertEquals("{\"_embedded\":{\"domains\":[]}}", response);
        verify(interceptor, times(1)).intercept(any(), any(), any());
        mockServer.verify();
    }
}
