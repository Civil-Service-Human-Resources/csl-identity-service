package uk.gov.cabinetoffice.csl.service.client.csl;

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

class CSLServiceClientConfigTest {

    @Test
    void cslServiceClient_shouldConfigureBaseUrlAndOAuthInterceptor() {
        RestTemplateOAuthInterceptor interceptor =
                mock(RestTemplateOAuthInterceptor.class, withSettings().defaultAnswer(Answers.CALLS_REAL_METHODS));
        doAnswer(invocation -> {
            HttpRequest req = invocation.getArgument(0);
            req.getHeaders().setBearerAuth("mocked-bearer-token");
            byte[] body = invocation.getArgument(1);
            ClientHttpRequestExecution execution = invocation.getArgument(2);
            return execution.execute(req, body);
        }).when(interceptor).intercept(any(), any(), any());

        CSLServiceClientConfig config = new CSLServiceClientConfig(interceptor);
        ReflectionTestUtils.setField(config, "cslServiceBaseUrl", "http://csl-service.local");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        IHttpClient client = config.cslServiceClient(builder);

        mockServer.expect(requestTo("http://csl-service.local/api/learners"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer mocked-bearer-token"))
                .andRespond(withSuccess("{\"result\":\"ok\"}", MediaType.APPLICATION_JSON));

        String response = client.executeRequest(RequestEntity.get("/api/learners").build(), String.class);

        assertEquals("{\"result\":\"ok\"}", response);
        verify(interceptor, times(1)).intercept(any(), any(), any());
        mockServer.verify();
    }
}
