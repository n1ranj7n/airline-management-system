package alms.ui;

import alms.domain.Entities.Refund;
import alms.domain.Enums.RefundReason;
import alms.domain.Fmt;
import alms.domain.Rules.RefundQuote;
import alms.service.Documents;
import alms.service.Views.FinanceOverview;
import alms.service.Views.LedgerRow;
import alms.service.Views.MethodSummary;
import alms.service.Views.Receipt;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/** UC11 Reconcile payments: R6.4 refund quote, R6.5 record refund, R6.6 finance overview derived from ledger entries. */
public class FinancePanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final JTextField from = Ui.field("", 9), to = Ui.field("", 9);
    private final JLabel gross = tile(), refunds = tile(), net = tile(), tickets = tile(), failed = tile(), reconciled = tile();
    private final DataTable<MethodSummary> methods = new DataTable<>(
            DataTable.Col.<MethodSummary>of("Method", 100, MethodSummary::method),
            DataTable.Col.<MethodSummary>of("Payments", 70, MethodSummary::count),
            DataTable.Col.<MethodSummary>of("Amount", 100, m -> Fmt.money(m.amount())));
    private final DataTable<LedgerRow> ledger = new DataTable<>(
            DataTable.Col.<LedgerRow>of("Time", 125, r -> Fmt.dt(r.at())),
            DataTable.Col.<LedgerRow>of("Type", 70, LedgerRow::type),
            DataTable.Col.<LedgerRow>of("Reference", 110, LedgerRow::reference),
            DataTable.Col.<LedgerRow>of("PNR", 70, LedgerRow::pnr),
            DataTable.Col.<LedgerRow>of("Method", 90, LedgerRow::method),
            DataTable.Col.<LedgerRow>of("Status", 80, LedgerRow::status),
            DataTable.Col.<LedgerRow>of("Amount", 100, r -> signed(r.amount())));
    private final JComboBox<RefundReason> reason = new JComboBox<>(RefundReason.values());
    private final JTextArea quote = Ui.textArea(4, 40);

    public FinancePanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        LocalDate today = LocalDate.now();
        from.setText(today.minusDays(30).format(Fmt.INPUT_D));
        to.setText(today.format(Fmt.INPUT_D));

        JPanel bar = Ui.flow(Ui.bold("From"), Ui.withHint(from, "yyyy-MM-dd"), Ui.bold("To"), Ui.withHint(to, "yyyy-MM-dd"),
                Ui.primary("Show overview", this::refresh));
        JPanel tiles = new JPanel(new GridLayout(1, 6, 8, 0));
        tiles.setOpaque(false);
        tiles.add(tileCard("Gross sales", gross));
        tiles.add(tileCard("Refunds", refunds));
        tiles.add(tileCard("Net receipts", net));
        tiles.add(tileCard("Tickets sold", tickets));
        tiles.add(tileCard("Failed attempts", failed));
        tiles.add(tileCard("Ledger check", reconciled));
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(Ui.card("Accounting period", bar), BorderLayout.NORTH);
        top.add(tiles, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        methods.setPreferredSize(new Dimension(280, 100));
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.add(methods, BorderLayout.CENTER);
        JSplitPane mid = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, Ui.card("Payment method summary", left), Ui.card("Payment and refund ledger", ledger));
        mid.setResizeWeight(0.25);
        mid.setBorder(null);
        mid.setOpaque(false);
        add(mid, BorderLayout.CENTER);

        JPanel tools = new JPanel(new BorderLayout(8, 0));
        tools.setOpaque(false);
        tools.add(Ui.flow(Ui.bold("Reason"), reason, Ui.secondary("Quote refund", this::quoteRefund), Ui.secondary("Record refund", this::recordRefund),
                Ui.secondary("Save receipt (PDF)", this::receipt)), BorderLayout.NORTH);
        quote.setText("Select a payment in the ledger, then quote or record its refund. A refund is recorded once per payment and only after the booking is cancelled.");
        tools.add(new JScrollPane(quote), BorderLayout.CENTER);
        tools.setPreferredSize(new Dimension(100, 150));
        add(Ui.card("Refund tools (R6.4, R6.5)", tools), BorderLayout.SOUTH);
    }

    private static JLabel tile() {
        JLabel l = new JLabel(" ", SwingConstants.CENTER);
        l.setFont(Ui.BOLD.deriveFont(18f));
        return l;
    }

    private static JPanel tileCard(String title, JLabel value) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Ui.LINE), BorderFactory.createEmptyBorder(8, 8, 8, 8)));
        JLabel t = Ui.hint(title);
        t.setHorizontalAlignment(SwingConstants.CENTER);
        p.add(t, BorderLayout.NORTH);
        p.add(value, BorderLayout.CENTER);
        return p;
    }

    private static String signed(BigDecimal v) {
        return v.signum() < 0 ? "-" + Fmt.money(v.negate()) : Fmt.money(v);
    }

    @Override public void refresh() {
        Ui.guard(this, () -> {
            LocalDate f = Fmt.parseDate(from.getText(), "From"), t = Fmt.parseDate(to.getText(), "To");
            FinanceOverview o = ctx.app.reports.financeOverview(ctx.user(), f, t);
            gross.setText(Fmt.money(o.gross()));
            refunds.setText(Fmt.money(o.refunds()));
            net.setText(Fmt.money(o.net()));
            tickets.setText(String.valueOf(o.tickets()));
            failed.setText(String.valueOf(o.failedAttempts()));
            reconciled.setText(o.reconciled() ? "Reconciled" : "MISMATCH");
            reconciled.setForeground(o.reconciled() ? Ui.GREEN : Ui.RED);
            net.setForeground(Ui.NAVY);
            refunds.setForeground(Ui.RED);
            methods.setRows(o.byMethod());
            ledger.setRows(ctx.app.reports.ledger(ctx.user(), f, t));
        });
    }

    private LedgerRow need() {
        LedgerRow r = ledger.selected();
        if (r == null) Ui.info(this, "Select a payment in the ledger first.");
        return r;
    }

    private void quoteRefund() {
        LedgerRow r = need();
        if (r == null) return;
        Ui.guard(this, () -> {
            RefundQuote q = ctx.app.finance.quoteRefund(ctx.user(), r.paymentId(), (RefundReason) reason.getSelectedItem());
            quote.setText("Payment " + r.reference() + " (PNR " + r.pnr() + ")\nRefundable: " + Fmt.money(q.refundable()) + "\nRetained: "
                    + Fmt.money(q.retained()) + "\n" + q.explanation());
        });
    }

    private void recordRefund() {
        LedgerRow r = need();
        if (r == null) return;
        Ui.guard(this, () -> {
            Refund rf = ctx.app.finance.recordRefund(ctx.user(), r.paymentId(), (RefundReason) reason.getSelectedItem());
            quote.setText("Refund ledger entry " + rf.operationKey + ": " + Fmt.money(rf.amount) + " (retained " + Fmt.money(rf.retained)
                    + ")\nRepeating this action never creates a second entry for the same payment.");
            refresh();
        });
    }

    private void receipt() {
        LedgerRow r = need();
        if (r == null) return;
        Ui.guard(this, () -> {
            Receipt rc = ctx.app.finance.receipt(ctx.user(), r.pnr());
            Ui.savePdf(this, "receipt-" + rc.pnr() + ".pdf", "ALMS payment receipt", Documents.receiptLines(rc));
        });
    }
}
