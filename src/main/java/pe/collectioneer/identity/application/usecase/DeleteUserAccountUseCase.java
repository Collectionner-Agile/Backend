package pe.collectioneer.identity.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class DeleteUserAccountUseCase {

    private final UserRepositoryPort userRepository;
    private final PasswordEncoder passwordEncoder;

    public DeleteUserAccountUseCase(UserRepositoryPort userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public void execute(Long targetUserId, String currentPassword) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();
        if (!targetUserId.equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para eliminar la cuenta de otro usuario.");
        }

        var user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + targetUserId));
        if (user.getPasswordHash() == null ||
                !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BadCredentialsException("La contraseña actual es incorrecta.");
        }
        userRepository.deleteById(targetUserId);
    }
}
