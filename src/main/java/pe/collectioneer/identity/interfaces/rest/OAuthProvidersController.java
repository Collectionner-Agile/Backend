package pe.collectioneer.identity.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Tells clients which external sign-in providers the server can complete, so the
 * app can hide or explain a provider instead of opening a browser on a dead route.
 */
@RestController
@RequestMapping("/api/v1/auth/oauth")
public class OAuthProvidersController {
    private final boolean enabled;

    public OAuthProvidersController(@Value("${oauth.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    @GetMapping("/providers")
    @Operation(summary = "Proveedores de inicio de sesión externo disponibles")
    public ResponseEntity<Map<String, Boolean>> providers() {
        // OAuthClientConfig refuses to start without both credential pairs, so
        // "enabled" implies Google and GitHub are fully configured.
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(Map.of("google", enabled, "github", enabled));
    }
}
