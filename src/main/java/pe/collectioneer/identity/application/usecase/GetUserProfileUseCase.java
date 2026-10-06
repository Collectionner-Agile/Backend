package pe.collectioneer.identity.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.UserResponse;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;

@Service
public class GetUserProfileUseCase {

    private final UserRepositoryPort userRepository;

    public GetUserProfileUseCase(UserRepositoryPort userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public UserResponse execute(Long userId) {
        UserAccount account = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario", userId));
        return UserResponse.fromDomain(account);
    }

    @Transactional(readOnly = true)
    public UserResponse executeByUsername(String username) {
        UserAccount account = userRepository.findByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Usuario", username));
        return UserResponse.fromDomain(account);
    }
}
