package pe.collectioneer.notification.interfaces.rest;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.collectioneer.notification.domain.model.Notification;
import pe.collectioneer.notification.domain.repository.NotificationRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.PageResult;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

/** The current user's notifications (authenticated). */
@RestController
@RequestMapping("/api/v1/users/me/notifications")
@Tag(name = "Notifications", description = "Notificaciones del usuario actual")
public class NotificationController {

    public record NotificationResponse(
            Long id,
            String type,
            String title,
            String body,
            @JsonProperty("targetType") String targetType,
            @JsonProperty("targetId") Long targetId,
            @JsonProperty("createdAt") String createdAt,
            boolean read
    ) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.id(), n.type(), n.title(), n.body(), n.targetType(), n.targetId(),
                    n.createdAt().toString(), n.readAt() != null);
        }
    }

    public record Unread(long unread) {
    }

    private final NotificationRepositoryPort notifications;

    public NotificationController(NotificationRepositoryPort notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    @Operation(summary = "Mis notificaciones, las más nuevas primero (paginado)")
    public ResponseEntity<PageResult<NotificationResponse>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResult.bounds(page, size);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                notifications.page(SecurityUtils.getRequiredCurrentUserId(), page, size).map(NotificationResponse::from));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Cuántas notificaciones sin leer tengo")
    public ResponseEntity<Unread> unread() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Unread(notifications.unreadCount(SecurityUtils.getRequiredCurrentUserId())));
    }

    @PostMapping("/{id}/read")
    @Operation(summary = "Marcar una notificación como leída")
    public ResponseEntity<Void> read(@PathVariable Long id) {
        if (!notifications.markRead(SecurityUtils.getRequiredCurrentUserId(), id)) {
            throw new EntityNotFoundException("Notificación", id);
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    @Operation(summary = "Marcar todas como leídas")
    public ResponseEntity<Unread> readAll() {
        Long me = SecurityUtils.getRequiredCurrentUserId();
        notifications.markAllRead(me);
        return ResponseEntity.ok(new Unread(notifications.unreadCount(me)));
    }
}
