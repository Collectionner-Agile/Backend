package pe.collectioneer.identity.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Tells clients which account features the server can complete, so the app does not offer
 * one that would lead nowhere.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthFeaturesController {
    private final boolean passwordRecovery;

    public AuthFeaturesController(@Value("${mail.provider:none}") String mailProvider) {
        // EmailSenders treats a blank provider like "none": nothing is sent.
        String provider = mailProvider.trim();
        this.passwordRecovery = !provider.isEmpty() && !"none".equalsIgnoreCase(provider);
    }

    @GetMapping("/features")
    @Operation(summary = "Funciones de cuenta disponibles en este servidor")
    public ResponseEntity<Map<String, Boolean>> features() {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(Map.of("passwordRecovery", passwordRecovery));
    }
}
