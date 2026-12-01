package pe.collectioneer.shared.infrastructure.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import pe.collectioneer.shared.domain.AuthenticationFailedException;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.DomainException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.RateLimitExceededException;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.domain.ServiceUnavailableException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.domain.UnsupportedContentException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleEntityNotFound(EntityNotFoundException ex, WebRequest request) {
        log.warn("Entity not found: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Resource Not Found");
        problem.setType(URI.create("https://collectioneer.art/errors/not-found"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
    }

    @ExceptionHandler(BusinessRuleValidationException.class)
    public ResponseEntity<ProblemDetail> handleBusinessRuleViolation(BusinessRuleValidationException ex, WebRequest request) {
        log.warn("Business rule violation: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Business Rule Violation");
        problem.setType(URI.create("https://collectioneer.art/errors/business-rule-violation"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problem);
    }

    @ExceptionHandler(ResourceConflictException.class)
    public ResponseEntity<ProblemDetail> handleResourceConflict(ResourceConflictException ex, WebRequest request) {
        log.warn("Resource conflict: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Resource Conflict");
        problem.setType(URI.create("https://collectioneer.art/errors/conflict"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleConcurrentModification(ObjectOptimisticLockingFailureException ex, WebRequest request) {
        log.warn("Concurrent modification rejected: {}", ex.getPersistentClassName());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "El recurso cambió mientras se procesaba la solicitud. Actualiza los datos e inténtalo nuevamente.");
        problem.setTitle("Concurrent Modification");
        problem.setType(URI.create("https://collectioneer.art/errors/conflict"));
        enrichProblemDetail(problem, "CONCURRENT_MODIFICATION", request);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    /** The database gave up on one of two operations that were waiting for each other. */
    @ExceptionHandler({PessimisticLockingFailureException.class, jakarta.persistence.PessimisticLockException.class,
            org.hibernate.exception.LockAcquisitionException.class})
    public ResponseEntity<ProblemDetail> handleLockFailure(Exception ex, WebRequest request) {
        log.warn("Lock failure: {}", ex.getClass().getSimpleName());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "El recurso cambió mientras se procesaba la solicitud. Actualiza los datos e inténtalo nuevamente.");
        problem.setTitle("Concurrent Modification");
        problem.setType(URI.create("https://collectioneer.art/errors/conflict"));
        enrichProblemDetail(problem, "CONCURRENT_MODIFICATION", request);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(AuthenticationFailedException.class)
    public ResponseEntity<ProblemDetail> handleAuthFailed(AuthenticationFailedException ex, WebRequest request) {
        log.warn("Authentication failed: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
        problem.setTitle("Authentication Failed");
        problem.setType(URI.create("https://collectioneer.art/errors/unauthorized"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(UnauthorizedOperationException.class)
    public ResponseEntity<ProblemDetail> handleUnauthorizedOp(UnauthorizedOperationException ex, WebRequest request) {
        log.warn("Unauthorized operation: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        problem.setTitle("Access Denied");
        problem.setType(URI.create("https://collectioneer.art/errors/forbidden"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleSpringAccessDenied(AccessDeniedException ex, WebRequest request) {
        log.warn("Access denied: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Acceso denegado: no cuenta con los permisos necesarios.");
        problem.setTitle("Access Denied");
        problem.setType(URI.create("https://collectioneer.art/errors/forbidden"));
        enrichProblemDetail(problem, "ACCESS_DENIED", request);
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(problem);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleSpringAuthException(AuthenticationException ex, WebRequest request) {
        log.warn("Spring authentication error: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Credenciales inválidas.");
        problem.setTitle("Authentication Failed");
        problem.setType(URI.create("https://collectioneer.art/errors/unauthorized"));
        enrichProblemDetail(problem, "AUTHENTICATION_FAILED", request);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleServiceUnavailable(ServiceUnavailableException ex, WebRequest request) {
        log.warn("Service unavailable: {} ({})", ex.getMessage(), ex.getErrorCode());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Service Unavailable");
        problem.setType(URI.create("https://collectioneer.art/errors/service-unavailable"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem);
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ProblemDetail> handleRateLimit(RateLimitExceededException ex, WebRequest request) {
        log.warn("Rate limit exceeded: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
        problem.setTitle("Too Many Requests");
        problem.setType(URI.create("https://collectioneer.art/errors/rate-limited"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(problem);
    }

    @ExceptionHandler(UnsupportedContentException.class)
    public ResponseEntity<ProblemDetail> handleUnsupportedContent(UnsupportedContentException ex, WebRequest request) {
        HttpStatus status = ex.isTooLarge() ? HttpStatus.PAYLOAD_TOO_LARGE : HttpStatus.UNSUPPORTED_MEDIA_TYPE;
        log.warn("Rejected upload: {}", ex.getErrorCode());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problem.setTitle(ex.isTooLarge() ? "Payload Too Large" : "Unsupported Media Type");
        problem.setType(URI.create("https://collectioneer.art/errors/unsupported-content"));
        enrichProblemDetail(problem, ex.getErrorCode(), request);
        return ResponseEntity.status(status).body(problem);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> handleIllegalArgument(IllegalArgumentException ex, WebRequest request) {
        log.warn("Illegal argument: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Invalid Request Argument");
        problem.setType(URI.create("https://collectioneer.art/errors/invalid-argument"));
        enrichProblemDetail(problem, "INVALID_ARGUMENT", request);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUncaughtException(Exception ex, WebRequest request) {
        log.error("Unhandled internal server error: ", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Ha ocurrido un error interno. Intente nuevamente más tarde.");
        problem.setTitle("Internal Server Error");
        problem.setType(URI.create("https://collectioneer.art/errors/internal-error"));
        enrichProblemDetail(problem, "INTERNAL_SERVER_ERROR", request);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {

        List<Map<String, String>> validationErrors = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            Map<String, String> error = new HashMap<>();
            error.put("field", fieldError.getField());
            error.put("message", fieldError.getDefaultMessage());
            validationErrors.add(error);
        }

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Los datos enviados no superaron las validaciones requeridas.");
        problem.setTitle("Validation Failed");
        problem.setType(URI.create("https://collectioneer.art/errors/validation-failed"));
        problem.setProperty("validationErrors", validationErrors);
        enrichProblemDetail(problem, "VALIDATION_FAILED", request);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problem);
    }

    private void enrichProblemDetail(ProblemDetail problem, String errorCode, WebRequest request) {
        problem.setProperty("errorCode", errorCode);
        problem.setProperty("timestamp", Instant.now().toString());
        if (request instanceof ServletWebRequest servletRequest) {
            problem.setInstance(URI.create(servletRequest.getRequest().getRequestURI()));
        }
    }
}
