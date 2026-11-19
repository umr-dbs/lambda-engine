package de.umr.lambda.rest.engine;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.event.Event;
import de.umr.lambda.rest.RequestHandler;
import de.umr.lambda.rest.engine.query.NativeBridgeReplayOperator;
import de.umr.lambda.rest.engine.query.QueryDescription;

/**
 * 
 */
public class SynchronousQueryHandler implements RequestHandler<QueryDescription, Cursor<Event>> {

	private final ChronicleEngine engine;

	/**
	 * Creates a new SynchronousQueryHandler instance
	 * 
	 * @param engine
	 */
	public SynchronousQueryHandler(ChronicleEngine engine) {
		this.engine = engine;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Future<Cursor<Event>> postRequest(QueryDescription request) throws InterruptedException {
        return CompletableFuture.completedFuture(
        		new NativeBridgeReplayOperator(engine.getIndexes(), request)
		);
	}

}
