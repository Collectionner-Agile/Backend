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
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Social", description = "Endpoints canónicos para interacciones sociales, publicaciones, comentarios y reseñas")
public class SocialController {

    private final CreatePostUseCase createPostUseCase;
    private final GetPostByIdUseCase getPostByIdUseCase;
    private final GetCommentsUseCase getCommentsUseCase;
    private final AddCommentUseCase addCommentUseCase;
    private final GetReviewsUseCase getReviewsUseCase;
    private final AddReviewUseCase addReviewUseCase;
    private final pe.collectioneer.social.application.usecase.UpdatePostUseCase updatePostUseCase;
    private final pe.collectioneer.social.application.usecase.DeletePostUseCase deletePostUseCase;
    private final pe.collectioneer.social.application.usecase.DeleteCommentUseCase deleteCommentUseCase;
    private final pe.collectioneer.social.application.usecase.DeleteReviewUseCase deleteReviewUseCase;

    public SocialController(
            CreatePostUseCase createPostUseCase,
            GetPostByIdUseCase getPostByIdUseCase,
            GetCommentsUseCase getCommentsUseCase,
            AddCommentUseCase addCommentUseCase,
            GetReviewsUseCase getReviewsUseCase,
            AddReviewUseCase addReviewUseCase,
            pe.collectioneer.social.application.usecase.UpdatePostUseCase updatePostUseCase,
            pe.collectioneer.social.application.usecase.DeletePostUseCase deletePostUseCase,
            pe.collectioneer.social.application.usecase.DeleteCommentUseCase deleteCommentUseCase,
            pe.collectioneer.social.application.usecase.DeleteReviewUseCase deleteReviewUseCase) {
        this.createPostUseCase = createPostUseCase;
        this.getPostByIdUseCase = getPostByIdUseCase;
        this.getCommentsUseCase = getCommentsUseCase;
        this.addCommentUseCase = addCommentUseCase;
        this.getReviewsUseCase = getReviewsUseCase;
        this.addReviewUseCase = addReviewUseCase;
        this.updatePostUseCase = updatePostUseCase;
        this.deletePostUseCase = deletePostUseCase;
        this.deleteCommentUseCase = deleteCommentUseCase;
        this.deleteReviewUseCase = deleteReviewUseCase;
    }

    @PostMapping("/posts")
    @Operation(summary = "Crear nueva publicación en una comunidad (Autenticado)")
    public ResponseEntity<PostResponse> createPost(@Valid @RequestBody CreatePostRequest request) {
        PostResponse post = createPostUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(post);
    }

    @GetMapping("/posts/{id}")
    @Operation(summary = "Obtener detalle de publicación por ID")
    public ResponseEntity<PostResponse> getPostById(@PathVariable Long id) {
        PostResponse post = getPostByIdUseCase.execute(id);
        return ResponseEntity.ok(post);
    }

    @PutMapping("/posts/{id}")
    @Operation(summary = "Actualizar contenido de una publicación (Autenticado / Autor)")
    public ResponseEntity<PostResponse> updatePost(
            @PathVariable Long id,
            @Valid @RequestBody pe.collectioneer.social.application.dto.UpdatePostRequest request) {
        PostResponse updated = updatePostUseCase.execute(id, request);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/posts/{id}")
    @Operation(summary = "Eliminar una publicación (Autenticado / Autor)")
    public ResponseEntity<Void> deletePost(@PathVariable Long id) {
        deletePostUseCase.execute(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/posts/{id}/comments")
    @Operation(summary = "Listar comentarios de una publicación")
    public ResponseEntity<List<CommentResponse>> getPostComments(@PathVariable Long id) {
        List<CommentResponse> comments = getCommentsUseCase.execute("POST", id);
        return ResponseEntity.ok(comments);
    }

    @PostMapping("/posts/{id}/comments")
    @Operation(summary = "Agregar comentario a una publicación (Autenticado)")
    public ResponseEntity<CommentResponse> addPostComment(
            @PathVariable Long id,
            @Valid @RequestBody CreateCommentRequest request) {
        CommentResponse comment = addCommentUseCase.execute("POST", id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(comment);
    }

    @DeleteMapping("/posts/{postId}/comments/{commentId}")
    @Operation(summary = "Eliminar comentario de una publicación (Autenticado / Autor)")
    public ResponseEntity<Void> deletePostComment(
            @PathVariable Long postId,
            @PathVariable Long commentId) {
        boolean belongsToPost = getCommentsUseCase.execute("POST", postId).stream()
                .anyMatch(comment -> comment.id().equals(commentId));
        if (!belongsToPost) throw new BusinessRuleValidationException("El comentario no pertenece a la publicación indicada.", "COMMENT_POST_MISMATCH");
        deleteCommentUseCase.execute(commentId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/comments/{id}")
    @Operation(summary = "Eliminar un comentario por ID (Autenticado / Autor)")
    public ResponseEntity<Void> deleteComment(@PathVariable Long id) {
        deleteCommentUseCase.execute(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/collectibles/{id}/comments")
    @Operation(summary = "Listar comentarios de un coleccionable")
    public ResponseEntity<List<CommentResponse>> getCollectibleComments(@PathVariable Long id) {
        List<CommentResponse> comments = getCommentsUseCase.execute("COLLECTIBLE", id);
        return ResponseEntity.ok(comments);
    }

    @PostMapping("/collectibles/{id}/comments")
    @Operation(summary = "Agregar comentario a un coleccionable (Autenticado)")
    public ResponseEntity<CommentResponse> addCollectibleComment(
            @PathVariable Long id,
            @Valid @RequestBody CreateCommentRequest request) {
        CommentResponse comment = addCommentUseCase.execute("COLLECTIBLE", id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(comment);
    }

    @GetMapping("/collectibles/{id}/reviews")
    @Operation(summary = "Listar reseñas y calificaciones de un coleccionable")
    public ResponseEntity<List<ReviewResponse>> getCollectibleReviews(@PathVariable Long id) {
        List<ReviewResponse> reviews = getReviewsUseCase.execute(id);
        return ResponseEntity.ok(reviews);
    }

    @PostMapping("/collectibles/{id}/reviews")
    @Operation(summary = "Publicar reseña y calificación para un coleccionable (Autenticado)")
    public ResponseEntity<ReviewResponse> addCollectibleReview(
            @PathVariable Long id,
            @Valid @RequestBody CreateReviewRequest request) {
        if (request.collectibleId() != null && !request.collectibleId().equals(id)) {
            throw new BusinessRuleValidationException("El coleccionable de la ruta y del cuerpo deben coincidir.", "COLLECTIBLE_ID_MISMATCH");
        }
        CreateReviewRequest effectiveRequest = request.collectibleId() != null
                ? request
                : new CreateReviewRequest(id, request.content(), request.rating(), request.reviewerId());
        ReviewResponse review = addReviewUseCase.execute(effectiveRequest, effectiveRequest.reviewerId());
        return ResponseEntity.status(HttpStatus.CREATED).body(review);
    }

    @DeleteMapping("/collectibles/{collectibleId}/reviews/{reviewId}")
    @Operation(summary = "Eliminar una reseña de coleccionable (Autenticado / Autor)")
    public ResponseEntity<Void> deleteCollectibleReview(
            @PathVariable Long collectibleId,
            @PathVariable Long reviewId) {
        boolean belongsToCollectible = getReviewsUseCase.execute(collectibleId).stream()
                .anyMatch(review -> review.id().equals(reviewId));
        if (!belongsToCollectible) throw new BusinessRuleValidationException("La reseña no pertenece al coleccionable indicado.", "REVIEW_COLLECTIBLE_MISMATCH");
        deleteReviewUseCase.execute(reviewId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/reviews/{id}")
    @Operation(summary = "Eliminar una reseña por ID (Autenticado / Autor)")
    public ResponseEntity<Void> deleteReview(@PathVariable Long id) {
        deleteReviewUseCase.execute(id);
        return ResponseEntity.noContent().build();
    }
}
