package pe.collectioneer.identity.infrastructure.oauth;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;

import java.util.List;
import java.util.Map;

@Component
public class GitHubEmailService {
    private final RestClient client = RestClient.builder()
            .baseUrl("https://api.github.com")
            .defaultHeader("Accept", "application/vnd.github+json")
            .requestFactory(requestFactory())
            .build();

    private static SimpleClientHttpRequestFactory requestFactory() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(4));
        return factory;
    }

    public String verifiedEmail(String accessToken) {
        try {
            List<Map<String, Object>> emails = client.get().uri("/user/emails")
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve().body(new ParameterizedTypeReference<>() {});
            if (emails == null) throw new BadCredentialsException("GitHub no entregó correo verificado");
            return emails.stream()
                    .filter(item -> Boolean.TRUE.equals(item.get("verified")))
                    .filter(item -> Boolean.TRUE.equals(item.get("primary")))
                    .map(item -> item.get("email"))
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .filter(email -> !email.isBlank())
                    .findFirst()
                    .orElseThrow(() -> new BadCredentialsException("GitHub no entregó correo verificado"));
        } catch (BadCredentialsException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new BadCredentialsException("No se pudo verificar correo de GitHub", e);
        }
    }
}
