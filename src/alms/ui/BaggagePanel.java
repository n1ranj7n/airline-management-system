package alms.ui;

import alms.domain.Config;
import alms.domain.Entities.Bag;
import alms.domain.Entities.BagEvent;
import alms.domain.Enums.BagStatus;
import alms.domain.Fmt;
import alms.domain.Rules;
import alms.service.Views.GroundView;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** UC09 Accept baggage (R5.4) and UC10 Track baggage (R5.5). */
public class BaggagePanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final JTextField ref = Ui.field("", 12), weight = Ui.field("", 6), tag = Ui.field("", 12), note = Ui.field("", 16);
    private final JLabel booking = Ui.bold("No booking loaded.");
    private final JLabel message = new JLabel(" ");
    private final JLabel bagInfo = Ui.bold("No bag selected.");
    private final JComboBox<BagStatus> next = new JComboBox<>();
    private final DataTable<Bag> bags = new DataTable<>(
            DataTable.Col.<Bag>of("Tag", 95, b -> b.tagNo),
            DataTable.Col.<Bag>of("Weight kg", 70, b -> b.weightKg),
            DataTable.Col.<Bag>of("Excess charge", 100, b -> Fmt.money(b.excessCharge)),
            DataTable.Col.<Bag>of("Status", 90, b -> b.status.name()));
    private final DataTable<BagEvent> history;
    private GroundView current;
    private String currentTag;

    public BaggagePanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        history = new DataTable<>(
                DataTable.Col.<BagEvent>of("State", 90, e -> e.state.name()),
                DataTable.Col.<BagEvent>of("Time", 120, e -> Fmt.dt(e.eventTime)),
                DataTable.Col.<BagEvent>of("Operator", 80, e -> ctx.app.ground.operatorName(e.actorId)),
                DataTable.Col.<BagEvent>of("Note", 200, e -> e.note));

        // left: accept bags
        JPanel load = Ui.flow(Ui.bold("PNR or ticket"), ref, Ui.primary("Load booking", this::load));
        JPanel reg = Ui.flow(Ui.bold("Bag weight (kg)"), Ui.withHint(weight, "e.g. 18.5"), Ui.success("Register bag", this::register));
        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.setOpaque(false);
        JPanel head = new JPanel(new GridLayout(3, 1, 0, 2));
        head.setOpaque(false);
        head.add(load);
        head.add(booking);
        message.setForeground(Ui.RED);
        message.setFont(Ui.BOLD);
        head.add(message);
        left.add(head, BorderLayout.NORTH);
        left.add(bags, BorderLayout.CENTER);
        JPanel foot = new JPanel(new GridLayout(2, 1));
        foot.setOpaque(false);
        foot.add(reg);
        foot.add(Ui.hint("<html>Up to " + Config.MAX_BAGS + " bags of " + Config.MAX_BAG_KG + " kg each. " + Config.FREE_BAG_KG
                + " kg free combined; excess " + Fmt.money(Config.EXCESS_RATE_PER_KG) + " per kg. Only checked-in passengers can check bags. Double click a bag to track it.</html>"));
        left.add(foot, BorderLayout.SOUTH);

        // right: track bag
        JPanel find = Ui.flow(Ui.bold("Bag tag"), Ui.withHint(tag, "e.g. BAG0000001"), Ui.primary("Find bag", this::find));
        JPanel update = Ui.flow(Ui.bold("Next state"), next, Ui.bold("Note"), note, Ui.success("Record state", this::advance));
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setOpaque(false);
        JPanel rhead = new JPanel(new GridLayout(2, 1));
        rhead.setOpaque(false);
        rhead.add(find);
        rhead.add(bagInfo);
        right.add(rhead, BorderLayout.NORTH);
        right.add(history, BorderLayout.CENTER);
        JPanel rfoot = new JPanel(new GridLayout(2, 1));
        rfoot.setOpaque(false);
        rfoot.add(update);
        rfoot.add(Ui.hint("<html>Progression: ACCEPTED, SCREENED, LOADED, UNLOADED, CLAIMED.<br>MISHANDLED can be recorded from any active state and is recovered to CLAIMED.</html>"));
        right.add(rfoot, BorderLayout.SOUTH);

        JPanel grid = new JPanel(new GridLayout(1, 2, 10, 0));
        grid.setOpaque(false);
        grid.add(Ui.card("Accept checked baggage", left));
        grid.add(Ui.card("Track baggage", right));
        add(grid, BorderLayout.CENTER);
        bags.onDoubleClick(b -> { tag.setText(b.tagNo); find(); });
        next.setEnabled(false);
    }

    @Override public void refresh() { /* nothing to preload */ }

    private void load() {
        try {
            current = ctx.app.ground.retrieve(ctx.user(), ref.getText());
            message.setText(" ");
            showBooking();
        } catch (RuntimeException e) {
            current = null;
            bags.setRows(List.of());
            booking.setText("No booking loaded.");
            message.setText(Ui.describe(e));
        }
    }

    private void showBooking() {
        var r = current.itinerary().reservation();
        booking.setText(r.pnr + "  " + current.itinerary().passengerName() + "  seat " + r.seatNo + "  [" + r.status + "]  "
                + current.itinerary().flight().flightNo);
        bags.setRows(ctx.app.ground.bagsOf(r.id));
    }

    private void register() {
        if (current == null) { Ui.info(this, "Load a booking first."); return; }
        Ui.guard(this, () -> {
            Bag b = ctx.app.ground.registerBag(ctx.user(), current.itinerary().reservation().id, Ui.decimal(weight.getText(), "Bag weight"));
            weight.setText("");
            current = ctx.app.ground.retrieve(ctx.user(), current.itinerary().reservation().pnr);
            showBooking();
            Ui.info(this, "Bag tag " + b.tagNo + " created for " + b.weightKg + " kg. Excess baggage charge: " + Fmt.money(b.excessCharge) + ".");
        });
    }

    private void find() {
        Ui.guard(this, () -> {
            try {
                Bag b = ctx.app.ground.findBag(tag.getText());
                currentTag = b.tagNo;
                showBag(b);
            } catch (RuntimeException e) {
                currentTag = null;
                bagInfo.setText("No bag selected.");
                history.setRows(List.of());
                next.removeAllItems();
                next.setEnabled(false);
                throw e;
            }
        });
    }

    private void showBag(Bag b) {
        bagInfo.setText(b.tagNo + "   " + b.weightKg + " kg   current state: " + b.status);
        bagInfo.setForeground(Ui.statusColor(b.status.name()));
        List<BagEvent> events = new ArrayList<>(ctx.app.ground.history(b.id));
        events.sort(Comparator.comparing((BagEvent e) -> e.eventTime).thenComparing(e -> e.id));
        history.setRows(events);
        next.removeAllItems();
        List<BagStatus> options = new ArrayList<>(Rules.nextBag(b.status));
        options.sort(Comparator.naturalOrder());
        for (BagStatus s : options) next.addItem(s);
        next.setEnabled(!options.isEmpty());
    }

    private void advance() {
        if (currentTag == null || next.getSelectedItem() == null) { Ui.info(this, "Find a bag with a next state first."); return; }
        Ui.guard(this, () -> {
            Bag b = ctx.app.ground.advanceBag(ctx.user(), currentTag, (BagStatus) next.getSelectedItem(), note.getText());
            note.setText("");
            showBag(b);
            if (current != null) showBooking();
        });
    }
}
