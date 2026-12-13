package com.dispatchx.eta.client;

import com.dispatchx.eta.dto.MlEtaRequest;
import com.dispatchx.eta.dto.MlEtaResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Component
public class EtaPredictionClient {

    public static class InvalidMlResponseException extends IllegalStateException {
        public InvalidMlResponseException(String message) {
            super(message);
        }
    }

    private final RestClient restClient;
    private final boolean mlEnabled;

    public EtaPredictionClient(
            @Value("${dispatchx.ml.base-url:http://localhost:8000}") String baseUrl,
            @Value("${dispatchx.ml.enabled:true}") boolean mlEnabled,
            @Value("${dispatchx.ml.connect-timeout-ms:1500}") int connectTimeoutMs,
            @Value("${dispatchx.ml.read-timeout-ms:2500}") int readTimeoutMs
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        this.mlEnabled = mlEnabled;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    public MlEtaResponse predict(MlEtaRequest request) {
        if (!mlEnabled) {
            throw new IllegalStateException("ML ETA service is disabled by configuration");
        }
        MlEtaResponse response = restClient.post()
                .uri("/predict-eta")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(MlEtaResponse.class);

        if (response == null
                || !Double.isFinite(response.predictedDurationMinutes())
                || response.predictedDurationMinutes() <= 0.0
                || response.predictedDurationMinutes() > 600.0
                || response.modelVersion() == null
                || response.modelVersion().isBlank()) {
            throw new InvalidMlResponseException("Invalid or out-of-range response from ML ETA service");
        }
        return response;
    }
}
