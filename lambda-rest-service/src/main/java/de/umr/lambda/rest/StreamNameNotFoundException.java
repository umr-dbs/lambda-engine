package de.umr.lambda.rest;

public class StreamNameNotFoundException extends RuntimeException {

    /** The serialVersionUID */
    private static final long serialVersionUID = 1L;

    /**
     * Creates a new StreamNameNotFoundException instance
     * @param message
     */
    public StreamNameNotFoundException(String message) {
        super(message);
    }

    /**
     * Creates a new StreamNameNotFoundException instance
     * @param message
     * @param cause
     */
    public StreamNameNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
