package com.tezza.lending.common.exception;

/**
 * Base type for all "X not found" errors across every module.
 * <p>
 * Subclasses (e.g. {@code CustomerNotFoundException}, {@code LoanNotFoundException})
 * live in their own feature package but MUST extend this class and supply a
 * {@code resource} name and {@code identifier}. Doing so guarantees every 404
 * response in the API — regardless of which module raised it — is handled by
 * the single {@link GlobalExceptionHandler#handleNotFound} handler and comes
 * back with an identical JSON shape.
 */
public abstract class ResourceNotFoundException extends RuntimeException {

    private final String resource;
    private final String identifier;

    protected ResourceNotFoundException(String resource, String identifier) {
        super(resource + " not found with id: " + identifier);
        this.resource = resource;
        this.identifier = identifier;
    }

    public String getResource() {
        return resource;
    }

    public String getIdentifier() {
        return identifier;
    }
}
