package alms.service;

import alms.domain.Entities.User;

/** The signed in identity. It holds the user and role only, never the password (R1.1). */
public final class Session {
    private User user;

    public Session(User user) { this.user = user; }

    public User user() { return user; }
    public boolean active() { return user != null; }

    /** R1.4: clears the identity so the next protected action is rejected until a new login succeeds. */
    public void clear() { user = null; }
}
