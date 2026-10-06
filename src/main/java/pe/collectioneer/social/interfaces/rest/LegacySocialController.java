package pe.collectioneer.social.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.social.application.dto.CommentResponse;
import pe.collectioneer.social.application.dto.CreateCommentRequest;
import pe.collectioneer.social.application.dto.CreatePostRequest;
import pe.collectioneer.social.application.dto.CreateReviewRequest;
import pe.collectioneer.social.application.dto.PostResponse;
import pe.collectioneer.social.application.dto.ReviewResponse;
import pe.collectioneer.social.application.usecase.*;

import java.util.List;

@RestController
@Tag(name = "Legacy Social", description = "Endpoints de compatibilidad con clientes existentes para publicaciones, comentarios y reseñas")
public class LegacySocialController {

    private final CreatePostUseCase createPostUseCase;
    private final GetPostByIdUseCase getPostByIdUseCase;
    private final GetCommentsUseCase getCommentsUseCase;
    private final AddCommentUseCase addCommentUseCase;
    private final GetReviewsUseCase getReviewsUseCase;
    private final AddReviewUseCase addReviewUseCase;

    public LegacySocialController(
            CreatePostUseCase createPostUseCase,
            GetPostByIdUseCase getPostByIdUseCase,
            GetCommentsUseCase getCommentsUseCase,
            AddCommentUseCase addCommentUseCase,
            GetReviewsUseCase getReviewsUseCase,
            AddReviewUseCase addReviewUseCase) {
        this.createPostUseCase = createPostUseCase;
        this.getPostByIdUseCase = getPostByIdUseCase;
        this.getCommentsUseCase = getCommentsUseCase;
        this.addCommentUseCase = addCommentUseCase;
        this.getReviewsUseCase = getReviewsUseCase;
        this.addReviewUseCase = addReviewUseCase;
    }

    @PostMapping("/new-post")
    @Operation(summary = "Compatibilidad: Crear publicación en comunidad")
    public ResponseEntity<PostResponse> legacyCreatePost(@Valid @RequestBody CreatePostRequest request) {
        PostResponse post = createPostUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(post);
    }

    @GetMapping("/posts/{id}")
    @Operation(summary = "Compatibilidad: Obtener publicación por ID")
    public ResponseEntity<PostResponse> legacyGetPostById(@PathVariable Long id) {
        PostResponse post = getPostByIdUseCase.execute(id);
        return ResponseEntity.ok(post);
    }

    @GetMapping({"/post/{id}/comments", "/posts/{id}/comments"})
    @Operation(summary = "Compatibilidad: Listar comentarios de publicación")
    public ResponseEntity<List<CommentResponse>> legacyGetPostComments(@PathVariable Long id) {
        List<CommentResponse> comments = getCommentsUseCase.execute("POST", id);
        return ResponseEntity.ok(comments);
    }

    @PostMapping({"/post/{id}/comment", "/post/{id}/comments", "/posts/{id}/comments"})
    @Operation(summary = "Compatibilidad: Agregar comentario a publicación")
    public ResponseEntity<CommentResponse> legacyAddPostComment(
            @PathVariable Long id,
            @Valid @RequestBody CreateCommentRequest request) {
        CommentResponse comment = addCommentUseCase.execute("POST", id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(comment);
    }

    @GetMapping({"/collectible/{id}/comments", "/collectibles/{id}/comments"})
    @Operation(summary = "Compatibilidad: Listar comentarios de coleccionable")
    public ResponseEntity<List<CommentResponse>> legacyGetCollectibleComments(@PathVariable Long id) {
        List<CommentResponse> comments = getCommentsUseCase.execute("COLLECTIBLE", id);
        return ResponseEntity.ok(comments);
    }

    @PostMapping({"/collectible/{id}/comments", "/collectibles/{id}/comments"})
    @Operation(summary = "Compatibilidad: Agregar comentario a coleccionable")
    public ResponseEntity<CommentResponse> legacyAddCollectibleComment(
            @PathVariable Long id,
            @Valid @RequestBody CreateCommentRequest request) {
        CommentResponse comment = addCommentUseCase.execute("COLLECTIBLE", id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(comment);
    }

    @GetMapping({"/collectible/{id}/reviews", "/collectibles/{id}/reviews"})
    @Operation(summary = "Compatibilidad: Listar reseñas de coleccionable")
    public ResponseEntity<List<ReviewResponse>> legacyGetCollectibleReviews(@PathVariable Long id) {
        List<ReviewResponse> reviews = getReviewsUseCase.execute(id);
        return ResponseEntity.ok(reviews);
    }

    @PostMapping("/collectible/new-review")
    @Operation(summary = "Compatibilidad: Publicar reseña de coleccionable")
    public ResponseEntity<ReviewResponse> legacyAddReview(@Valid @RequestBody CreateReviewRequest request) {
        ReviewResponse review = addReviewUseCase.execute(request, request.reviewerId());
        return ResponseEntity.status(HttpStatus.CREATED).body(review);
    }
}
