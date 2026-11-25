package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.recognition.domain.repository.RecognitionUsagePort;

import java.time.Instant;
import java.util.Optional;

@Component
public class RecognitionUsageAdapter implements RecognitionUsagePort {

    private final SpringDataRecognitionUsageRepository usage;

    public RecognitionUsageAdapter(SpringDataRecognitionUsageRepository usage) {
        this.usage = usage;
    }

    // REQUIRES_NEW everywhere: the limiter's correctness depends on each step being committed
    // before the next one runs, whatever transaction the caller is in.

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long record(Long userId, Instant usedAt) {
        return usage.save(new RecognitionUsageJpaEntity(userId, usedAt)).getId();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public long countAfter(Long userId, Instant since) {
        return usage.countByUserIdAndUsedAtAfter(userId, since);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<Instant> oldestAfter(Long userId, Instant since) {
        return Optional.ofNullable(usage.findOldestAfter(userId, since));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(long usageId) {
        usage.deleteById(usageId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeUpTo(Instant cutoff) {
        return usage.deleteUpTo(cutoff);
    }
}
