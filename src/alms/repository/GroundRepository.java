package alms.repository;

import alms.domain.Entities.Bag;
import alms.domain.Entities.BagEvent;
import alms.domain.Entities.CheckIn;
import alms.infrastructure.Database;

import java.util.Comparator;
import java.util.List;

public class GroundRepository {
    private final Database db;
    GroundRepository(Database db) { this.db = db; }

    public CheckIn insertCheckIn(CheckIn c) { return db.s().checkIns.insert(c); }
    public CheckIn checkInOf(long reservationId) { return db.s().checkIns.first(c -> c.reservationId == reservationId); }

    public Bag insertBag(Bag b) { return db.s().bags.insert(b); }
    public Bag bagByTag(String tag) { return db.s().bags.first(b -> b.tagNo.equals(tag)); }
    public List<Bag> bagsOf(long reservationId) { return db.s().bags.where(b -> b.reservationId == reservationId); }
    public long nextTagNumber() { return db.s().nextSequence("bag"); }

    public BagEvent insertEvent(BagEvent e) { return db.s().bagEvents.insert(e); }
    public List<BagEvent> eventsOf(long bagId) {
        List<BagEvent> l = db.s().bagEvents.where(e -> e.bagId == bagId);
        l.sort(Comparator.comparing((BagEvent e) -> e.eventTime).thenComparing(e -> e.id));
        return l;
    }
}
