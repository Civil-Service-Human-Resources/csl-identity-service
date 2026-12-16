package uk.gov.cabinetoffice.csl.service.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import uk.gov.cabinetoffice.csl.exception.GenericServerException;

import java.net.URI;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpClientTest {

    private MockRestServiceServer mockServer;
    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8080");
        mockServer = MockRestServiceServer.bindTo(builder).build();
        httpClient = new HttpClient(builder.build());
    }

    @Test
    void executeRequest_shouldSendGetRequestAndReturnBody() {
        mockServer.expect(requestTo("http://localhost:8080/domains"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Custom-Header", "test-value"))
                .andRespond(withSuccess("{\"status\":\"ok\"}", MediaType.APPLICATION_JSON));

        RequestEntity<Void> request = RequestEntity
                .get(URI.create("/domains"))
                .header("X-Custom-Header", "test-value")
                .build();

        String response = httpClient.executeRequest(request, String.class);

        assertEquals("{\"status\":\"ok\"}", response);
        mockServer.verify();
    }

    @Test
    void executeRequest_shouldSendPostRequestWithFormBodyAndReturnBody() {
        mockServer.expect(requestTo("http://localhost:8080/oauth2/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().formDataContains(Map.of("grant_type", "client_credentials")))
                .andRespond(withSuccess("{\"access_token\":\"token-123\"}", MediaType.APPLICATION_JSON));

        MultiValueMap<String, String> formBody = new LinkedMultiValueMap<>();
        formBody.add("grant_type", "client_credentials");

        RequestEntity<MultiValueMap<String, String>> request = RequestEntity
                .post("/oauth2/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formBody);

        String response = httpClient.executeRequest(request, String.class);

        assertEquals("{\"access_token\":\"token-123\"}", response);
        mockServer.verify();
    }

    @Test
    void executeRequest_shouldHandleVoidResponseWithTextPlainBody() {
        mockServer.expect(requestTo("http://localhost:8080/signout"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("OK", MediaType.TEXT_PLAIN));

        RequestEntity<Void> request = RequestEntity
                .post("/signout")
                .build();

        Void response = httpClient.executeRequest(request, Void.class);

        assertNull(response);
        mockServer.verify();
    }

    @Test
    void executeRequest_shouldThrowGenericServerExceptionWhenVoidEndpointReturnsError() {
        mockServer.expect(requestTo("http://localhost:8080/signout"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                        .contentType(MediaType.TEXT_PLAIN)
                        .body("Internal Server Error"));

        RequestEntity<Void> request = RequestEntity
                .post("/signout")
                .build();

        GenericServerException exception = assertThrows(
                GenericServerException.class,
                () -> httpClient.executeRequest(request, Void.class)
        );

        assertEquals("System error", exception.getMessage());
        mockServer.verify();
    }

    @Test
    void executeRequest_shouldThrowGenericServerExceptionWhenEndpointReturnsError() {
        mockServer.expect(requestTo("http://localhost:8080/oauth2/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_request\"}"));

        RequestEntity<String> request = RequestEntity
                .post("/oauth2/token")
                .body("grant_type=invalid");

        GenericServerException exception = assertThrows(
                GenericServerException.class,
                () -> httpClient.executeRequest(request, String.class)
        );

        assertEquals("System error", exception.getMessage());
        mockServer.verify();
    }
}
