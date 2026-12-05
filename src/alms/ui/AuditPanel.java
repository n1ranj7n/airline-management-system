package alms.ui;

import alms.domain.Entities.AuditEvent;
import alms.domain.Fmt;

import javax.swing.*;
import java.awt.*;

/** NF11 Auditability: state changes, payment decisions and refunds with actor and timestamp. */
public class AuditPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final DataTable<AuditEvent> table = new DataTable<>(
            DataTable.Col.<AuditEvent>of("Time", 130, e -> Fmt.dt(e.at)),
            DataTable.Col.<AuditEvent>of("Actor", 80, e -> e.actorName),
            DataTable.Col.<AuditEvent>of("Event", 130, e -> e.eventType),
            DataTable.Col.<AuditEvent>of("Target", 120, e -> e.target),
            DataTable.Col.<AuditEvent>of("State", 110, e -> e.outcome),
            DataTable.Col.<AuditEvent>of("Detail", 360, e -> e.detail));

    public AuditPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        add(Ui.card("Most recent 300 audit events", table), BorderLayout.CENTER);
        add(Ui.flow(Ui.primary("Refresh", this::refresh)), BorderLayout.SOUTH);
    }

    @Override public void refresh() { Ui.guard(this, () -> table.setRows(ctx.app.reports.auditTrail(ctx.user(), 300))); }
}
