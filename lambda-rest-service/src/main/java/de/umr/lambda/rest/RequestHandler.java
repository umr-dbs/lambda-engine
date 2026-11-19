package de.umr.lambda.rest;

import java.util.concurrent.Future;

public interface RequestHandler<R, A> {

    Future<A> postRequest(R request) throws InterruptedException;
}
