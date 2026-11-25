package pe.collectioneer.social.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.application.usecase.UserListsUseCase;
import pe.collectioneer.social.application.usecase.UserListsUseCase.Kind;

import java.util.List;

/** The current user's favorite pieces and watched auctions (authenticated). */
@RestController
@RequestMapping("/api/v1/users/me")
@Tag(name = "My lists", description = "Favoritos y subastas seguidas del usuario actual")
public class MyListsController {

    public record Ids(List<Long> ids) {
    }

    private final UserListsUseCase lists;

    public MyListsController(UserListsUseCase lists) {
        this.lists = lists;
    }

    private static Long me() {
        return SecurityUtils.getRequiredCurrentUserId();
    }

    private static Kind kind(String list) {
        return switch (list) {
            case "favorites" -> Kind.FAVORITES;
            case "watchlist" -> Kind.WATCHLIST;
            default -> throw new pe.collectioneer.shared.domain.EntityNotFoundException("Lista no encontrada: " + list);
        };
    }

    @GetMapping("/{list:favorites|watchlist}")
    @Operation(summary = "Ids de mis favoritos (piezas) o de mi watchlist (subastas), los últimos primero")
    public ResponseEntity<Ids> get(@PathVariable String list) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Ids(lists.ids(kind(list), me())));
    }

    @PutMapping("/{list:favorites|watchlist}/{id}")
    @Operation(summary = "Agregar una pieza a favoritos o una subasta a la watchlist (idempotente)")
    public ResponseEntity<Void> add(@PathVariable String list, @PathVariable Long id) {
        lists.add(kind(list), me(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{list:favorites|watchlist}/{id}")
    @Operation(summary = "Quitar de favoritos o de la watchlist (idempotente)")
    public ResponseEntity<Void> remove(@PathVariable String list, @PathVariable Long id) {
        lists.remove(kind(list), me(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{list:favorites|watchlist}/sync")
    @Operation(summary = "Subir lo guardado en el teléfono y recibir la lista completa del servidor")
    public ResponseEntity<Ids> sync(@PathVariable String list, @RequestBody Ids body) {
        return ResponseEntity.ok(new Ids(lists.sync(kind(list), me(), body == null ? List.of() : body.ids())));
    }
}
