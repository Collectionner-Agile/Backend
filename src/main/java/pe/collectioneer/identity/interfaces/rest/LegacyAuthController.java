package pe.collectioneer.identity.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.identity.application.dto.*;
import pe.collectioneer.identity.application.usecase.*;

import java.util.Map;

@RestController
@Tag(name = "Legacy Authentication", description = "Endpoints de compatibilidad directa con clientes existentes")
public class LegacyAuthController {

    private final LoginUseCase loginUseCase;
    private final RegisterUserUseCase registerUserUseCase;
    private final ForgotPasswordUseCase forgotPasswordUseCase;
    private final ResetPasswordUseCase resetPasswordUseCase;

    public LegacyAuthController(
            LoginUseCase loginUseCase,
            RegisterUserUseCase registerUserUseCase,
            ForgotPasswordUseCase forgotPasswordUseCase,
            ResetPasswordUseCase resetPasswordUseCase) {
        this.loginUseCase = loginUseCase;
        this.registerUserUseCase = registerUserUseCase;
        this.forgotPasswordUseCase = forgotPasswordUseCase;
        this.resetPasswordUseCase = resetPasswordUseCase;
    }

    @PostMapping("/login")
    @Operation(summary = "Compatibilidad: Iniciar sesión")
    public ResponseEntity<LoginResponse> legacyLogin(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = loginUseCase.execute(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/register-user")
    @Operation(summary = "Compatibilidad: Registrar usuario")
    public ResponseEntity<RegisterUserResponse> legacyRegister(@Valid @RequestBody RegisterUserRequest request) {
        RegisterUserResponse response = registerUserUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Compatibilidad: Olvido de contraseña")
    public ResponseEntity<Map<String, String>> legacyForgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        forgotPasswordUseCase.execute(request);
        return ResponseEntity.ok(Map.of(
                "message", "Si existe una cuenta con este correo, recibirás instrucciones para recuperarla."
        ));
    }

    @PostMapping("/change-password")
    @Operation(summary = "Compatibilidad: Cambiar contraseña con token")
    public ResponseEntity<Map<String, String>> legacyChangePassword(@Valid @RequestBody ResetPasswordRequest request) {
        resetPasswordUseCase.execute(request);
        return ResponseEntity.ok(Map.of(
                "message", "Contraseña actualizada exitosamente."
        ));
    }
}
