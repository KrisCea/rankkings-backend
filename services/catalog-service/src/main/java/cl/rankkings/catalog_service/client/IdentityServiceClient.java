package cl.rankkings.catalog_service.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Component
public class IdentityServiceClient {
    private final ObjectMapper mapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    @Value("${rankkings.identity-url:http://localhost:8081}")
    private String identityUrl;

    @Value("${rankkings.internal-key:}")
    private String internalKey;

    public IdentityServiceClient(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public boolean isVerified(String userId) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(
                        identityUrl + "/internal/users/" + URLEncoder.encode(userId, StandardCharsets.UTF_8)))
                .timeout(Duration.ofSeconds(3))
                .header("X-Internal-Key", internalKey)
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La cuenta titular no existe");
            }
            if (response.statusCode() != 200) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "No se pudo verificar la cuenta titular");
            }
            JsonNode user = mapper.readTree(response.body());
            return user.path("isVerified").asBoolean(false);
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Verificación de cuenta interrumpida");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Servicio de identidad no disponible");
        }
    }
}
