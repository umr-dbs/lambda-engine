package de.umr.lambda.rest.engine.attentionindex.utils;

import java.util.Iterator;
import java.util.Stack;

public class CombinedIterator<T> implements Iterator<T> {
    private Iterator<T> current;
    private final Stack<Iterator<T>> iters;

    public CombinedIterator(Stack<Iterator<T>> iters) {
        this.iters = iters;
        if (iters.isEmpty()) {
            current = new Iterator<T>() {
                @Override
                public boolean hasNext() {
                    return false;
                }

                @Override
                public T next() {
                    return null;
                }
            };
        } else {
            current = iters.pop();
        }
    }

    @Override
    public boolean hasNext() {
        if (current.hasNext()) {
            return true;
        } else {
            if (iters.isEmpty()) {
                return false;
            } else {
                current = iters.pop();
                return this.hasNext();
            }
        }
    }

    @Override
    public T next() {
        return current.next();
    }
}
