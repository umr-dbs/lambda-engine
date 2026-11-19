package de.umr.lambda.rest.engine.util;

import de.umr.event.Event;
import de.umr.jepc.v2.api.provider.ExternalStreamHandle;

public class DestinationEvent implements Event {

    private Event event;
    private ExternalStreamHandle destination;

    public DestinationEvent(Event event, ExternalStreamHandle destination) {
        this.event = event;
        this.destination = destination;
    }

    @Override
    public Object get(int i) {
        return event.get(i);
    }

    @Override
    public <T> T get(int i, Class<T> aClass) {
        return event.get(i, aClass);
    }

    @Override
    public long getT1() {
        return event.getT1();
    }

    @Override
    public long getT2() {
        return event.getT2();
    }

    @Override
    public int getNumberOfAttributes() {
        return event.getNumberOfAttributes();
    }

    @Override
    public Event window(long l, long l1) {
        return event.window(l, l1);
    }

    public void push(){
        destination.pushEvent(event);
    }
}
