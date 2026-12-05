package alms.repository;

import alms.domain.Entities.AuditEvent;
import alms.domain.Entities.Notification;
import alms.infrastructure.Database;

import java.util.Comparator;
import java.util.List;

public class AuditRepository {
    private final Database db;
    AuditRepository(Database db) { this.db = db; }

    public void add(AuditEvent e) { db.s().audit.insert(e); }
    public List<AuditEvent> latest(int limit) {
        List<AuditEvent> l = db.s().audit.all();
        l.sort(Comparator.comparing((AuditEvent e) -> e.at).thenComparing(e -> e.id).reversed());
        return l.size() > limit ? l.subList(0, limit) : l;
    }

    public void addNotification(Notification n) { db.s().notifications.insert(n); }
    public List<Notification> notificationsFor(long userId) {
        List<Notification> l = db.s().notifications.where(n -> n.userId == userId);
        l.sort(Comparator.comparing((Notification n) -> n.createdAt).reversed());
        return l;
    }
}
