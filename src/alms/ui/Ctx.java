package alms.ui;

import alms.AppContext;
import alms.domain.Entities.User;
import alms.service.Session;

import javax.swing.*;

/** Everything a screen needs: the services, the signed in session and the owning window. */
public final class Ctx {
    public final AppContext app;
    public final Session session;
    public final JFrame frame;

    public Ctx(AppContext app, Session session, JFrame frame) {
        this.app = app;
        this.session = session;
        this.frame = frame;
    }

    public User user() { return session.user(); }
}
