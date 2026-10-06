package pe.collectioneer.identity.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.UpdateUserProfileRequest;
import pe.collectioneer.identity.application.dto.UserResponse;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class UpdateUserProfileUseCase {

    private final UserRepositoryPort userRepository;

    public UpdateUserProfileUseCase(UserRepositoryPort userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional
    public UserResponse execute(Long targetUserId, UpdateUserProfileRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        // IDOR check: Users can only update their own profile unless admin
        if (!targetUserId.equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para modificar el perfil de otro usuario.");
        }

        UserAccount user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + targetUserId));

        user.updateProfile(request.name(), request.bio(), request.location(), request.avatarUrl());

        UserAccount updated = userRepository.save(user);
        return UserResponse.fromDomain(updated);
    }
}
