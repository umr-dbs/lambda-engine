package de.umr.lambda.rest.engine.query;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.cursor.impl.AbstractCursor;
import de.umr.chronicledb.common.query.cursor.impl.MapperCursor;
import de.umr.chronicledb.event.ep.CursorSourceEPA;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.jepc.v2.api.EPProvider;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.provider.EventSink;
import de.umr.jepc.v2.api.provider.QueryHandle;
import de.umr.jepc.v2.bridges.nat.NativeBridge;
import de.umr.jepc.v2.provider.def.DefaultEPProvider;
import de.umr.lambda.rest.engine.ChronicleEngine.IndexProvider;
import de.umr.lambda.rest.engine.util.DestinationEvent;
import de.umr.lambda.rest.engine.util.PriorityPeekCursor;

import java.io.IOException;
import java.util.*;

public class NativeBridgeReplayOperator extends AbstractCursor<Event> implements EventSink {

	//Setup
	private final IndexProvider			indexes;
	private final QueryDescription		request;

	//Output
	private final Queue<Event>			resultBuffer	= new ArrayDeque<>();

	//Cursor
	private Cursor<DestinationEvent>	inputCursor;

	//Stream
	private EPProvider					epProvider;


	public NativeBridgeReplayOperator(IndexProvider indexes, QueryDescription request) {
		this.indexes = indexes;
		this.request = request;
	}

	@Override
	public void receiveEvent(Event event) {
		resultBuffer.offer(event);
	}

	@Override
	protected Optional<Event> doOpen() throws IOException {
		epProvider = new DefaultEPProvider(new NativeBridge());

		final String virtualQueryName = "oneOffQuery";


		EPA query = request.getEpa();
		List<CursorSourceEPA> sources = new ArrayList<>();

		// Apply all optimizations
		for ( var si : indexes ) {
			query = si.optimizeEPA(query,request.getTemporalRange());
		}

		// Collect sources
		collectSources(query, sources);

		try {
			List<Cursor<DestinationEvent>> mapped = new ArrayList<>();
			// Register streams
			for ( var cs : sources ) {
				var esh = epProvider.registerExternalStream(cs.getName(), cs.getOutputSchema() );
				mapped.add( new MapperCursor<>(cs.getCursor(), e -> new DestinationEvent(e,esh)) );
			}

			inputCursor = new PriorityPeekCursor<>(mapped,Comparator.comparingLong(DestinationEvent::getT1));
			QueryHandle oneOff = epProvider.createQuery(virtualQueryName, query);
			epProvider.registerSink(oneOff, this);
			inputCursor.open();
		}
		catch (EPException e) {
			throw new IOException("Could not initialize EP query.", e);
		}

		Optional<Event> result = computeNext();
		final long realStart = request.getTemporalRange().getLower();
		while ( result.map( e -> e.getT2() <= realStart).orElse(false) ) {
			result = computeNext();
		}
		return result;
	}

	private void collectSources(EPA in, List<CursorSourceEPA> sources) {
		if ( in instanceof CursorSourceEPA )
			sources.add((CursorSourceEPA)in);
		else if ( in.getInputEPAs().length == 0 )
			throw new IllegalArgumentException("Query contains source that does not belong to a persistent stream: " + in);
		else {
			for ( EPA src : in.getInputEPAs() )
				collectSources(src, sources);
		}
	}

	@Override
	protected void doClose() throws IOException {
		resultBuffer.clear();
		try {
			inputCursor.close();
		}
		finally {
			if ( epProvider != null ) {
				epProvider.destroy(true);
				epProvider = null;
			}
		}
	}

	protected Optional<Event> computeNext() {
		if ( !resultBuffer.isEmpty() ) {
			return Optional.of(resultBuffer.poll());
		}

		while (resultBuffer.isEmpty() && inputCursor.hasNext()) {
			inputCursor.next().push();
		}
		if ( !inputCursor.hasNext() && epProvider != null ) {
			epProvider.destroy(true);
			epProvider = null;
		}

		if ( !resultBuffer.isEmpty() ) {
			return Optional.of(resultBuffer.poll());
		}
		return Optional.empty();
	}

	@Override
	public boolean convertGeometries() {
		return false;
	}
}
