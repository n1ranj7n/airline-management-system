package alms.repository;

import alms.domain.Entities.User;
import alms.domain.Enums.Role;
import alms.infrastructure.Database;

import java.util.Comparator;
import java.util.List;

public class UserRepository {
    private final Database db;
    UserRepository(Database db) { this.db = db; }

    public User insert(User u) { return db.s().users.insert(u); }
    public User byId(long id) { return db.s().users.get(id); }
    public User byUsername(String username) { return db.s().users.first(u -> u.username.equals(username)); }
    public boolean emailExists(String email) { return db.s().users.first(u -> u.email.equals(email)) != null; }
    public List<User> all() { return db.s().users.all(); }
    public List<User> byRole(Role r) {
        List<User> list = db.s().users.where(u -> u.role == r && u.active);
        list.sort(Comparator.comparing(u -> u.fullName));
        return list;
    }
    public long countActiveAdmins() { return db.s().users.where(u -> u.role == Role.ADMIN && u.active && !u.locked).size(); }
}
