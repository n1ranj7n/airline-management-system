package alms.domain;

/** Input failed format or business validation; the message names the field and the accepted format. */
public class ValidationException extends DomainException {
    private static final long serialVersionUID = 1L;
    public ValidationException(String message) { super(message); }
}
