package pe.collectioneer.identity.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import pe.collectioneer.identity.application.dto.*;
import pe.collectioneer.identity.application.usecase.*;
import pe.collectioneer.shared.infrastructure.security.ClientKeys;
import pe.collectioneer.shared.infrastructure.security.JwtRevocationService;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.identity.infrastructure.oauth.OAuthTicketService;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Endpoints canónicos de autenticación y gestión de contraseñas")
public class AuthController {

    private final LoginUseCase loginUseCase;
    private final RegisterUserUseCase registerUserUseCase;
    private final ForgotPasswordUseCase forgotPasswordUseCase;
    private final ResetPasswordUseCase resetPasswordUseCase;
    private final JwtRevocationService revocationService;
    private final ChangePasswordUseCase changePasswordUseCase;
    private final DeleteUserAccountUseCase deleteUserAccountUseCase;
    private final OAuthTicketService oauthTickets;
    private final AuthRateLimiter rateLimiter;

    @org.springframework.beans.factory.annotation.Value("${mail.provider:none}")
    private String mailProvider = "none";

    public AuthController(
            LoginUseCase loginUseCase,
            RegisterUserUseCase registerUserUseCase,
            ForgotPasswordUseCase forgotPasswordUseCase,
            ResetPasswordUseCase resetPasswordUseCase,
            JwtRevocationService revocationService,
            ChangePasswordUseCase changePasswordUseCase,
            DeleteUserAccountUseCase deleteUserAccountUseCase,
            OAuthTicketService oauthTickets,
            AuthRateLimiter rateLimiter) {
        this.loginUseCase = loginUseCase;
        this.registerUserUseCase = registerUserUseCase;
        this.forgotPasswordUseCase = forgotPasswordUseCase;
        this.resetPasswordUseCase = resetPasswordUseCase;
        this.revocationService = revocationService;
        this.changePasswordUseCase = changePasswordUseCase;
        this.deleteUserAccountUseCase = deleteUserAccountUseCase;
        this.oauthTickets = oauthTickets;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/login")
    @Operation(summary = "Iniciar sesión con credenciales")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                               HttpServletRequest servletRequest) {
        var attempt = rateLimiter.login(ClientKeys.of(servletRequest.getRemoteAddr()), request.username());
        LoginResponse response = loginUseCase.execute(request);
        attempt.succeeded();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/oauth/exchange")
    @Operation(summary = "Canjear una sola vez ticket OAuth por sesión JWT")
    public ResponseEntity<LoginResponse> exchangeOAuthTicket(@Valid @RequestBody OAuthTicketExchangeRequest request) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(oauthTickets.exchange(request.ticket()));
    }

    @PostMapping("/register")
    @Operation(summary = "Registrar nueva cuenta de usuario")
    public ResponseEntity<RegisterUserResponse> register(@Valid @RequestBody RegisterUserRequest request,
                                                         HttpServletRequest servletRequest) {
        rateLimiter.register(ClientKeys.of(servletRequest.getRemoteAddr()));
        RegisterUserResponse response = registerUserUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Solicitar recuperación de contraseña (anti-enumeración)")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request,
                                                              HttpServletRequest servletRequest) {
        rateLimiter.forgotPassword(ClientKeys.of(servletRequest.getRemoteAddr()), request.email());
        forgotPasswordUseCase.execute(request);
        // Same answer whether or not the address exists (no account enumeration).
        return ResponseEntity.ok(Map.of(
                "message", "none".equalsIgnoreCase(mailProvider.trim())
                        ? "Solicitud recibida. El canal para entregar instrucciones de recuperación aún no está configurado."
                        : "Si el correo está registrado, te enviaremos un código para restablecer tu contraseña."
        ));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Restablecer contraseña utilizando token de recuperación")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                                             HttpServletRequest servletRequest) {
        rateLimiter.resetPassword(ClientKeys.of(servletRequest.getRemoteAddr()));
        resetPasswordUseCase.execute(request);
        return ResponseEntity.ok(Map.of(
                "message", "Contraseña restablecida exitosamente."
        ));
    }

    @PostMapping("/logout")
    @Operation(summary = "Revocar la sesión JWT actual")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            revocationService.revoke(authorization.substring(7));
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/delete-account")
    @Operation(summary = "Eliminar cuenta después de verificar contraseña actual")
    public ResponseEntity<Void> deleteAccount(@Valid @RequestBody DeleteAccountRequest request, HttpServletRequest servletRequest) {
        deleteUserAccountUseCase.execute(SecurityUtils.getRequiredCurrentUserId(), request.currentPassword());
        String authorization = servletRequest.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            revocationService.revoke(authorization.substring(7));
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/change-password")
    @Operation(summary = "Cambiar contraseña verificando credencial actual")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        changePasswordUseCase.execute(request);
        return ResponseEntity.noContent().build();
    }
}
