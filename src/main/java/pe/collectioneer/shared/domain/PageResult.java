package pe.collectioneer.shared.domain;

import java.util.List;
import java.util.function.Function;

/**
 * One page of results without a total count (counting would scan the whole table on every page):
 * clients ask for the next page while {@code hasNext} is true.
 */
public record PageResult<T>(List<T> items, int page, int size, boolean hasNext) {

    public static final int MAX_SIZE = 50;

    public PageResult {
        items = List.copyOf(items);
    }

    public <R> PageResult<R> map(Function<T, R> mapper) {
        return new PageResult<>(items.stream().map(mapper).toList(), page, size, hasNext);
    }

    /** Validated page request values: page ≥ 0, 1 ≤ size ≤ {@link #MAX_SIZE}. */
    public static int[] bounds(int page, int size) {
        if (page < 0) throw new BusinessRuleValidationException("page debe ser 0 o mayor.", "INVALID_PAGE");
        if (size < 1 || size > MAX_SIZE) {
            throw new BusinessRuleValidationException("size debe estar entre 1 y " + MAX_SIZE + ".", "INVALID_PAGE_SIZE");
        }
        return new int[]{page, size};
    }
}
