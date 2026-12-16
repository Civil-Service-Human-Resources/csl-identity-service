package uk.gov.cabinetoffice.csl.service.client;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import uk.gov.cabinetoffice.csl.exception.GenericServerException;

@Slf4j
@AllArgsConstructor
public class HttpClient implements IHttpClient {

    private final RestClient restClient;

    @Override
    public <T, R> T executeRequest(RequestEntity<R> request, Class<T> responseClass) {
        try {
            log.debug("Sending request: {}", request);
            assert request.getMethod() != null;
            RestClient.RequestBodyUriSpec uriSpec = restClient.method(request.getMethod());

            RestClient.RequestBodySpec bodySpec;
            if (request instanceof RequestEntity.UriTemplateRequestEntity<R> templateRequest) {
                assert templateRequest.getVars() != null;
                bodySpec = uriSpec.uri(templateRequest.getUriTemplate(), templateRequest.getVars());
            } else {
                bodySpec = uriSpec.uri(request.getUrl().toString());
            }

            bodySpec.headers(headers -> headers.addAll(request.getHeaders()));

            if (request.getBody() != null) {
                bodySpec.body(request.getBody());
            }

            if (responseClass == Void.class || responseClass == void.class) {
                ResponseEntity<Void> response = bodySpec.retrieve().toBodilessEntity();
                log.debug("Request response: {}", response);
                return null;
            }

            ResponseEntity<T> response = bodySpec.retrieve().toEntity(responseClass);
            log.debug("Request response: {}", response);
            return response.getBody();
        } catch (RestClientResponseException e) {
            String msg = String.format("Error sending '%s' request to endpoint", request.getMethod());
            if (request.getBody() != null) {
                msg = String.format("%s Body was: %s.", msg, request.getBody().toString());
            }
            msg = String.format("%s Error was: %s", msg, e.getMessage());
            log.error(msg);
            throw new GenericServerException("System error");
        }
    }
}
