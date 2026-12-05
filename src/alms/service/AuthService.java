package alms.service;

import alms.domain.*;
import alms.domain.Entities.User;
import alms.domain.Enums.Role;
import alms.infrastructure.PasswordHasher;
import alms.repository.Repos;

import java.time.Clock;
import java.util.List;

/** M1 Identity and Accounts: R1.1 to R1.4. */
public class AuthService extends ServiceBase {
    public static final String GENERIC_LOGIN_ERROR = "Invalid username or password.";

    public AuthService(Repos repos, Clock clock) { super(repos, clock); }

    /** R1.1. The same message is used for an unknown username and a wrong password. */
    public User login(String username, String password) {
        String uname = Rules.normalizeUsername(username);
        if (uname.isEmpty() || password == null || password.isEmpty()) {
            throw new ValidationException("Enter both a username and a password.");
        }
        Object[] outcome = db.tx(() -> {
            User u = r.users.byUsername(uname);
            if (u == null) return new Object[]{"BAD", null};
            boolean ok = PasswordHasher.verify(password, u.salt, u.passwordHash);
            if (!ok) {
                u.failedAttempts++;
                if (u.failedAttempts >= Config.MAX_FAILED_LOGINS) u.locked = true;
                audit(u, "LOGIN", u.username, "FAILED", "Wrong password, attempt " + u.failedAttempts);
                return new Object[]{"BAD", null};
            }
            if (!u.active || u.locked) {
                audit(u, "LOGIN", u.username, "REJECTED", "Inactive or locked account");
                return new Object[]{"BLOCKED", null};
            }
            u.failedAttempts = 0;
            audit(u, "LOGIN", u.username, "OK", u.role.name());
            return new Object[]{"OK", u};
        });
        switch ((String) outcome[0]) {
            case "OK": return (User) outcome[1];
            case "BLOCKED": throw new DomainException("This account is inactive or locked. Contact an administrator.");
            default: throw new DomainException(GENERIC_LOGIN_ERROR);
        }
    }

    /** R1.2. Public registration always creates a PASSENGER. */
    public User register(String fullName, String email, String phone, String username, String password, String confirm) {
        return createAccount(null, fullName, email, phone, username, password, confirm, Role.PASSENGER);
    }

    /** R1.3. Administrators create internal accounts. */
    public User createUser(User caller, String fullName, String email, String phone, String username,
                           String password, Role role) {
        User actor = authorize(caller, Role.ADMIN);
        return createAccount(actor, fullName, email, phone, username, password, password, role);
    }

    private User createAccount(User actor, String fullName, String email, String phone, String username,
                               String password, String confirm, Role role) {
        String name = fullName == null ? "" : fullName.trim();
        String mail = Rules.normalizeEmail(email);
        String uname = Rules.normalizeUsername(username);
        String tel = phone == null ? "" : phone.trim();
        if (name.length() < 2) throw new ValidationException("Full name is required.");
        if (!Rules.EMAIL.matcher(mail).matches()) throw new ValidationException("Email must look like name@example.com.");
        if (!Rules.PHONE.matcher(tel).matches()) throw new ValidationException("Mobile number must be 10 digits starting with 6 to 9, for example 9876543210.");
        if (!Rules.USERNAME.matcher(uname).matches()) throw new ValidationException("Username must be 3 to 20 characters: lower case letters, digits, dot or underscore.");
        if (!Rules.strongPassword(password)) throw new ValidationException("Password needs at least 8 characters with an upper case letter, a lower case letter and a digit.");
        if (!password.equals(confirm)) throw new ValidationException("Password and confirmation do not match.");
        return db.tx(() -> {
            if (r.users.byUsername(uname) != null) throw new ValidationException("Username is required or already in use.");
            if (r.users.emailExists(mail)) throw new ValidationException("Email is already registered.");
            User u = new User();
            u.username = uname;
            u.fullName = name;
            u.email = mail;
            u.phone = tel;
            u.role = role;
            u.salt = PasswordHasher.newSalt();
            u.passwordHash = PasswordHasher.hash(password, u.salt);
            u.createdAt = now();
            r.users.insert(u);
            audit(actor == null ? u : actor, "USER_CREATE", u.username, "OK", role.name());
            return u;
        });
    }

    /** R1.3. The last active administrator cannot lose the role. */
    public void changeRole(User caller, long userId, Role newRole) {
        User actor = authorize(caller, Role.ADMIN);
        db.tx(() -> {
            User target = requireUser(userId);
            if (target.role == Role.ADMIN && newRole != Role.ADMIN && target.active && r.users.countActiveAdmins() <= 1) {
                throw new DomainException("The last active administrator cannot be changed to another role.");
            }
            Role old = target.role;
            target.role = newRole;
            audit(actor, "ROLE_CHANGE", target.username, "OK", old + " to " + newRole);
        });
    }

    /** Enables or disables an account. Enabling also clears a lockout. The last active administrator cannot be disabled. */
    public void setActive(User caller, long userId, boolean active) {
        User actor = authorize(caller, Role.ADMIN);
        db.tx(() -> {
            User target = requireUser(userId);
            if (!active && target.role == Role.ADMIN && target.active && r.users.countActiveAdmins() <= 1) {
                throw new DomainException("The last active administrator cannot be disabled.");
            }
            target.active = active;
            if (active) { target.locked = false; target.failedAttempts = 0; }
            audit(actor, active ? "USER_ENABLE" : "USER_DISABLE", target.username, "OK", "");
        });
    }

    public List<User> listUsers(User caller) {
        authorize(caller, Role.ADMIN);
        return r.users.all();
    }

    /** Active passenger accounts, used by reservation agents when booking on behalf of a passenger. */
    public List<User> passengers(User caller) {
        authorize(caller, Role.RESERVATION_AGENT, Role.ADMIN);
        return r.users.byRole(Role.PASSENGER);
    }

    private User requireUser(long id) {
        User u = r.users.byId(id);
        if (u == null) throw new DomainException("User not found.");
        return u;
    }
}
