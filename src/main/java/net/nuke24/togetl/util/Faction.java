package net.nuke24.togetl.util;

/**
 * Function + Action: consumes an input and acts through a context, optionally
 * producing a result ({@code Void} for purely side-effecting calls).
 *
 * <p>The curried alternative {@code Function<I, Something<C, R, E>>} expresses
 * the same shape but allocates an intermediate per call; fusing the two keeps
 * hot interpret loops allocation-free.</p>
 *
 * @param <I> input type
 * @param <C> context the call acts through
 * @param <R> result type ({@code Void} when only the context changes)
 * @param <E> thrown checked exception type
 */
public interface Faction<I, C, R, E extends Throwable> {
	R apply(I input, C context) throws E;
}
