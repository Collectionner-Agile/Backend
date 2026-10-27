package pe.collectioneer.identity.interfaces.rest;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth/oauth")
@ConditionalOnProperty(name = "oauth.enabled", havingValue = "true")
public class OAuthStartController {
    public static final String FLOW_SESSION_KEY = "collectioneer.oauth.flow";
    /** "web" (Astro frontend callback) or "mobile" (app deep link). */
    public static final String CLIENT_SESSION_KEY = "collectioneer.oauth.client";

    @GetMapping("/start/{provider}")
    public ResponseEntity<Void> start(@PathVariable String provider, @RequestParam String flow,
                                      @RequestParam(defaultValue = "web") String client,
                                      HttpServletRequest request) {
        if (!"google".equals(provider) && !"github".equals(provider)) {
            return ResponseEntity.badRequest().build();
        }
        if (!"web".equals(client) && !"mobile".equals(client)) {
            return ResponseEntity.badRequest().build();
        }
        try {
            UUID.fromString(flow);
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().build();
        }
        var session = request.getSession(true);
        session.setAttribute(FLOW_SESSION_KEY, flow);
        session.setAttribute(CLIENT_SESSION_KEY, client);
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, "/oauth2/authorization/" + provider)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("Referrer-Policy", "no-referrer")
                .build();
    }
}
