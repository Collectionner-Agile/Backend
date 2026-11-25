package pe.collectioneer.identity.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.identity.application.dto.UserResponse;
import pe.collectioneer.identity.application.dto.PublicUserResponse;
import pe.collectioneer.identity.application.usecase.GetUserProfileUseCase;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@RestController
@Tag(name = "Users", description = "Gestión de perfil y datos de custodio")
public class UserController {

    private final GetUserProfileUseCase getUserProfileUseCase;
    private final pe.collectioneer.identity.application.usecase.UpdateUserProfileUseCase updateUserProfileUseCase;
    private final pe.collectioneer.identity.application.usecase.DeleteUserAccountUseCase deleteUserAccountUseCase;
    private final pe.collectioneer.identity.application.usecase.UploadAvatarUseCase uploadAvatarUseCase;

    public UserController(
            GetUserProfileUseCase getUserProfileUseCase,
            pe.collectioneer.identity.application.usecase.UpdateUserProfileUseCase updateUserProfileUseCase,
            pe.collectioneer.identity.application.usecase.DeleteUserAccountUseCase deleteUserAccountUseCase,
            pe.collectioneer.identity.application.usecase.UploadAvatarUseCase uploadAvatarUseCase) {
        this.getUserProfileUseCase = getUserProfileUseCase;
        this.updateUserProfileUseCase = updateUserProfileUseCase;
        this.deleteUserAccountUseCase = deleteUserAccountUseCase;
        this.uploadAvatarUseCase = uploadAvatarUseCase;
    }

    @PutMapping("/api/v1/users/me/avatar")
    @Operation(summary = "Subir o reemplazar la foto de perfil (JPEG, PNG o WebP, hasta 2 MB)")
    public ResponseEntity<UserResponse> uploadAvatar(
            @jakarta.validation.Valid @RequestBody pe.collectioneer.identity.application.dto.AvatarUploadRequest request) {
        return ResponseEntity.ok(uploadAvatarUseCase.execute(SecurityUtils.getRequiredCurrentUserId(), request));
    }

    @GetMapping("/api/v1/users/{id}")
    @Operation(summary = "Obtener perfil de usuario por ID (Canónico)")
    public ResponseEntity<PublicUserResponse> getUserById(@PathVariable Long id) {
        UserResponse user = getUserProfileUseCase.execute(id);
        return ResponseEntity.ok(PublicUserResponse.from(user));
    }

    @GetMapping("/user/{id}")
    @Operation(summary = "Obtener perfil de usuario por ID (Compatibilidad)")
    public ResponseEntity<PublicUserResponse> legacyGetUserById(@PathVariable Long id) {
        UserResponse user = getUserProfileUseCase.execute(id);
        return ResponseEntity.ok(PublicUserResponse.from(user));
    }

    @GetMapping("/api/v1/auth/me")
    @Operation(summary = "Obtener información del usuario autenticado actual")
    public ResponseEntity<UserResponse> getCurrentUser() {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();
        UserResponse user = getUserProfileUseCase.execute(currentUserId);
        return ResponseEntity.ok(user);
    }

    @PutMapping("/api/v1/users/{id}")
    @Operation(summary = "Actualizar perfil de usuario por ID (Autenticado / Dueño)")
    public ResponseEntity<UserResponse> updateUser(
            @PathVariable Long id,
            @jakarta.validation.Valid @RequestBody pe.collectioneer.identity.application.dto.UpdateUserProfileRequest request) {
        UserResponse updated = updateUserProfileUseCase.execute(id, request);
        return ResponseEntity.ok(updated);
    }

    @PutMapping("/api/v1/users/me")
    @Operation(summary = "Actualizar perfil del usuario actual (Autenticado)")
    public ResponseEntity<UserResponse> updateCurrentUser(
            @jakarta.validation.Valid @RequestBody pe.collectioneer.identity.application.dto.UpdateUserProfileRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();
        UserResponse updated = updateUserProfileUseCase.execute(currentUserId, request);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/api/v1/users/{id}")
    @Operation(summary = "Eliminar cuenta de usuario por ID (Autenticado / Dueño)")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id, @jakarta.validation.Valid @RequestBody pe.collectioneer.identity.application.dto.DeleteAccountRequest request) {
        deleteUserAccountUseCase.execute(id, request.currentPassword());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/v1/users/me")
    @Operation(summary = "Eliminar cuenta del usuario actual (Autenticado)")
    public ResponseEntity<Void> deleteCurrentUser(@jakarta.validation.Valid @RequestBody pe.collectioneer.identity.application.dto.DeleteAccountRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();
        deleteUserAccountUseCase.execute(currentUserId, request.currentPassword());
        return ResponseEntity.noContent().build();
    }
}
