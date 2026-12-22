package uk.gov.cabinetoffice.csl.service.client.frontend;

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

class FrontendClientConfigTest {

    @Test
    void frontendClient_shouldConfigureBaseUrlAndOAuthInterceptor() {
        RestTemplateOAuthInterceptor interceptor =
                mock(RestTemplateOAuthInterceptor.class, withSettings().defaultAnswer(Answers.CALLS_REAL_METHODS));
        doAnswer(invocation -> {
            HttpRequest req = invocation.getArgument(0);
            req.getHeaders().setBearerAuth("mocked-bearer-token");
            byte[] body = invocation.getArgument(1);
            ClientHttpRequestExecution execution = invocation.getArgument(2);
            return execution.execute(req, body);
        }).when(interceptor).intercept(any(), any(), any());

        FrontendClientConfig config = new FrontendClientConfig("http://lpg-ui.local", interceptor);
        ReflectionTestUtils.setField(config, "lpgUiBaseUrl", "http://lpg-ui.local");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        IHttpClient client = config.frontendClient(builder);

        mockServer.expect(requestTo("http://lpg-ui.local/health"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"status\":\"UP\"}", MediaType.APPLICATION_JSON));

        String response = client.executeRequest(RequestEntity.get("/health").build(), String.class);

        assertEquals("{\"status\":\"UP\"}", response);
        verify(interceptor, times(1)).intercept(any(), any(), any());
        mockServer.verify();
    }
}
