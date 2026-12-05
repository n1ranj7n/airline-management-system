package alms.domain;

/** The actor's role does not permit the operation (NF3: enforced in the service layer, not only in the GUI). */
public class AuthorizationException extends DomainException {
    private static final long serialVersionUID = 1L;
    public AuthorizationException(String message) { super(message); }
}
