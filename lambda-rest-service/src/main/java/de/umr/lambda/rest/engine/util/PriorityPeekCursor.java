package de.umr.lambda.rest.engine.util;


import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.cursor.impl.AbstractCursor;
import de.umr.chronicledb.common.query.cursor.impl.PeekableCursor;

public class PriorityPeekCursor<T> extends AbstractCursor<T> {

    private List<PeekableCursor<T>> inputs = new ArrayList<>();
    private PriorityQueue<PeekableCursor<T>> resultCandidates;

    public PriorityPeekCursor(List<? extends Cursor<T>> inputs, Comparator<T> comparator) {
        for (Cursor<T> input : inputs) {
        	this.inputs.add( PeekableCursor.wrap(input) );
        }
        resultCandidates = new PriorityQueue<>(inputs.size(), (o1, o2) -> comparator.compare(o1.peek(), o2.peek()));
    }
    
    /**
	 * @{inheritDoc}
	 */
	@Override
	protected Optional<T> computeNext() throws IOException {
		if ( resultCandidates.isEmpty() )
			return Optional.empty();
		
		PeekableCursor<T> n = resultCandidates.poll();
		Optional<T> result = Optional.of(n.next());
		
		if ( n.hasNext() )
			resultCandidates.add(n);
		
		return result;
	}



	/**
	 * @{inheritDoc}
	 */
	@Override
	protected Optional<T> doOpen() throws IOException {
		for (PeekableCursor<T> value : inputs) {
			value.open();
			if(value.hasNext()){
	            resultCandidates.add(value);
	        }
		}
		return computeNext();
	}



	/**
	 * @{inheritDoc}
	 */
	@Override
	protected void doClose() throws IOException {
		for (Cursor<T> value : inputs) {
            value.close();
        }
	}
}
