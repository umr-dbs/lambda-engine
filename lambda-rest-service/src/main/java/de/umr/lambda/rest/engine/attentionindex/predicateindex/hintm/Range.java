package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

import java.util.Objects;

/**
 * Represents a range of values of type T.
 * 
 * @param <T>
 *            The value type.
 */
public class Range<T extends Comparable<T>> {

	private final T			lower;

	private final T			upper;

	private final boolean	lowerInclusive;

	private final boolean	upperInclusive;

	/**
	 * Creates a new Range instance
	 * @param lower The lower bound of this range.
	 * @param upper The upper bound of this range.
	 * @param lowerInclusive Indicator, if the lower bound is included in this range.
	 * @param upperInclusive Indicator, if the upper bound is included in this range.
	 */
	public Range(T lower, T upper, boolean lowerInclusive, boolean upperInclusive) {
		int c = lower.compareTo(upper);
		if ( c > 0 || c == 0 && !(lowerInclusive && upperInclusive) )
			throw new IllegalArgumentException(String.format("Illegal value range: %c%s, %s%s.",
				lowerInclusive ? '[' : '(', lower, upper, upperInclusive ? ']' : ')'));
		this.lower = lower;
		this.upper = upper;
		this.lowerInclusive = lowerInclusive;
		this.upperInclusive = upperInclusive;
	}

	public Range(T lower, T upper) {
		int c = lower.compareTo(upper);
		if ( c > 0)
			throw new IllegalArgumentException(String.format("Illegal value range: %c%s, %s%s.",
					'[', lower, upper, ']'));
		this.lower = lower;
		this.upper = upper;
		this.lowerInclusive = true;
		this.upperInclusive = true;
	}

	/**
	 * @return the lower
	 */
	public T getLower() {
		return this.lower;
	}

	/**
	 * @return the upper
	 */
	public T getUpper() {
		return this.upper;
	}

	/**
	 * @return the lowerInclusive
	 */
	public boolean isLowerInclusive() {
		return this.lowerInclusive;
	}

	/**
	 * @return the upperInclusive
	 */
	public boolean isUpperInclusive() {
		return this.upperInclusive;
	}

	/***
	 * @param value
	 *            The value to check.
	 * @return <code>true</code> if the given value is within this range,
	 *         <code>false</code> otherwise.
	 */
	public boolean contains(T value) {
		int lc, uc;
		lc = value.compareTo(lower);
		if ( lc < 0 || (lc == 0 && !lowerInclusive) )
			return false;

		uc = value.compareTo(upper);
		return uc <= 0 && (uc != 0 || upperInclusive);
	}

	/**
	 * Checks whether this range fully contains the given range.
	 * 
	 * @param other
	 *            The range to check.
	 * @return <code>true</code> if this range contains the given range,
	 *         <code>false</code> otherwise.
	 */
	public boolean contains(Range<T> other) {
		int lc = lower.compareTo(other.lower);
		int uc = upper.compareTo(other.upper);
		return (lc < 0 || lc == 0 && (lowerInclusive || !other.lowerInclusive)) && (uc > 0 || uc == 0 && (upperInclusive || !other.upperInclusive));
	}

	/**
	 * Checks whether this range is left of the given range.
	 * 
	 * @param other
	 *            The range to check.
	 * @return <code>true</code> if this range is left of the given one,
	 *         <code>false</code> otherwise.
	 */
	public boolean isLeftOf(Range<T> other) {
		int uc = this.upper.compareTo(other.lower);
		return (uc < 0 || uc == 0 && !(upperInclusive && other.lowerInclusive));
	}
	
	/**
	 * Checks whether this range is left of the given value.
	 * 
	 * @param value
	 *            The value to check.
	 * @return <code>true</code> if this range is left of the given value,
	 *         <code>false</code> otherwise.
	 */
	public boolean isLeftOf(T value) {
		int uc = this.upper.compareTo(value);
		return (uc < 0 || uc == 0 && !upperInclusive);
	}

	/**
	 * Checks whether this range is right of the given range.
	 * 
	 * @param other
	 *            The range to check.
	 * @return <code>true</code> if this range is right of the given one,
	 *         <code>false</code> otherwise.
	 */
	public boolean isRightOf(Range<T> other) {
		int lc = this.lower.compareTo(other.upper);
		return (lc > 0 || lc == 0 && !(lowerInclusive && other.upperInclusive));
	}
	
	/**
	 * Checks whether this range is right of the given value.
	 * 
	 * @param value
	 *            The value to check.
	 * @return <code>true</code> if this range is right of the given value,
	 *         <code>false</code> otherwise.
	 */
	public boolean isRightOf(T value) {
		int lc = this.lower.compareTo(value);
		return (lc > 0 || lc == 0 && !lowerInclusive);
	}

	/**
	 * Checks whether this and the given range are disjoint.
	 * 
	 * @param other
	 *            The range to check.
	 * @return <code>true</code> if this and the given range are disjoint,
	 *         <code>false</code> otherwise.
	 */
	public boolean isDisjointTo(Range<T> other) {
		return isLeftOf(other) || isRightOf(other);
	}

	/**
	 * Checks whether this and the given range overlap (i.e., their intersection
	 * is not empty).
	 * 
	 * @param other
	 *            The range to check.
	 * @return <code>true</code> if this and the given range overlap,
	 *         <code>false</code> otherwise.
	 */
	public boolean overlaps(Range<T> other) {
		return !isDisjointTo(other);
	}

	public Range<T> union(Range<T> other) {
		T nl, nu;
		boolean li, ui;

		int lc  = lower.compareTo(other.lower);
		int uc  = upper.compareTo(other.upper);

		// Lower bound
		if ( lc < 0 ) {
			nl = lower;
			li = lowerInclusive;
		}
		else if ( lc > 0 ) {
			nl = other.lower;
			li = other.lowerInclusive;
		}
		else {
			nl = lower;
			li = lowerInclusive || other.lowerInclusive;
		}

		// Upper bound
		if ( uc > 0 ) {
			nu = upper;
			ui = upperInclusive;
		}
		else if ( uc < 0 ) {
			nu = other.upper;
			ui = other.upperInclusive;
		}
		else {
			nu = upper;
			ui = upperInclusive || other.upperInclusive;
		}

		return new Range<>(nl, nu, li, ui );
	}

	/**
	 * Computes the intersection with the given range.
	 * The two ranges must not be disjoint.
	 * @param other The range to intersect with
	 * @return The intersection of the two ranges
	 */
	public Range<T> intersection(Range<T> other) {
		T nl, nu;
		boolean li, ui;

		int lc  = lower.compareTo(other.lower);
		int uc  = upper.compareTo(other.upper);

		// Lower bound
		if ( lc < 0 ) {
			nl = other.lower;
			li = other.lowerInclusive;
		}
		else if ( lc > 0 ) {
			nl = lower;
			li = lowerInclusive;
		}
		else {
			nl = lower;
			li = lowerInclusive && other.lowerInclusive;
		}

		// Upper bound
		if ( uc > 0 ) {
			nu = other.upper;
			ui = other.upperInclusive;
		}
		else if ( uc < 0 ) {
			nu = upper;
			ui = upperInclusive;
		}
		else {
			nu = upper;
			ui = upperInclusive && other.upperInclusive;
		}

		return new Range<>(nl, nu, li, ui );
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		Range<?> range = (Range<?>) o;
		return lowerInclusive == range.lowerInclusive &&
				upperInclusive == range.upperInclusive &&
				lower.equals(range.lower) &&
				upper.equals(range.upper);
	}

	@Override
	public int hashCode() {
		return Objects.hash(lower, upper, lowerInclusive, upperInclusive);
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public String toString() {
		return String.format("%c%s, %s%c", lowerInclusive ? '[' : '(', lower, upper, upperInclusive ? ']' : ')');
	}

}
