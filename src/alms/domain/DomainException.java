package alms.domain;

/** Typed domain error: a rule was violated and no partial change was kept. */
public class DomainException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public DomainException(String message) { super(message); }
}
