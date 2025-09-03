import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;


public class ExpenseTrackerApp extends JFrame {
    
    static class User {
        final String username;
        final String password; // Demo only (plaintext). For production, hash it.
        User(String u, String p) { this.username = u; this.password = p; }
    }

    static class Expense {
        final LocalDate date;
        final double amount;
        final String category;
        final String description;
        final String owner; // username
        Expense(LocalDate d, double a, String c, String desc, String owner) {
            this.date = d; this.amount = a; this.category = c; this.description = desc; this.owner = owner;
        }
    }

    static class Budget {
        final YearMonth month;
        final String category;
        final double limit;
        final String owner; // username
        Budget(YearMonth m, String cat, double lim, String owner) {
            this.month = m; this.category = cat; this.limit = lim; this.owner = owner;
        }
    }

    
    static class DataStore {
        private final Path baseDir;
        private final Path usersFile;
        private final Path expensesFile;
        private final Path budgetsFile;

        DataStore(Path baseDir) {
            this.baseDir = baseDir;
            this.usersFile = baseDir.resolve("users.txt");
            this.expensesFile = baseDir.resolve("expenses.csv");
            this.budgetsFile  = baseDir.resolve("budgets.csv");
            init();
        }

        private void init() {
            try {
                if (!Files.exists(baseDir)) Files.createDirectories(baseDir);
                if (!Files.exists(usersFile)) Files.createFile(usersFile);
                if (!Files.exists(expensesFile)) {
                    Files.createFile(expensesFile);
                    Files.write(expensesFile, ("username,date,amount,category,description\n").getBytes(), StandardOpenOption.APPEND);
                }
                if (!Files.exists(budgetsFile)) {
                    Files.createFile(budgetsFile);
                    Files.write(budgetsFile, ("username,month,category,limit\n").getBytes(), StandardOpenOption.APPEND);
                }
            } catch (IOException e) {
                throw new RuntimeException("Failed to init storage: " + e.getMessage());
            }
        }

        
        boolean register(String username, String password) {
            if (username.contains(":")) return false;
            if (getUser(username) != null) return false;
            try (BufferedWriter bw = Files.newBufferedWriter(usersFile, StandardOpenOption.APPEND)) {
                bw.write(username + ":" + password);
                bw.newLine();
                return true;
            } catch (IOException e) { return false; }
        }

        User getUser(String username) {
            try (BufferedReader br = Files.newBufferedReader(usersFile)) {
                String line;
                while ((line = br.readLine()) != null) {
                    String[] parts = line.split(":", 2);
                    if (parts.length == 2 && parts[0].equals(username)) {
                        return new User(parts[0], parts[1]);
                    }
                }
            } catch (IOException ignored) {}
            return null;
        }

        
        void addExpense(Expense ex) {
            DateTimeFormatter df = DateTimeFormatter.ISO_LOCAL_DATE;
            String row = String.join(",",
                    escape(ex.owner),
                    ex.date.format(df),
                    String.valueOf(ex.amount),
                    escape(ex.category),
                    escape(ex.description)
            );
            try {
                Files.write(expensesFile, (row + "\n").getBytes(), StandardOpenOption.APPEND);
            } catch (IOException e) { throw new RuntimeException(e); }
        }

        List<Expense> loadExpenses(String owner) {
            List<Expense> list = new ArrayList<>();
            DateTimeFormatter df = DateTimeFormatter.ISO_LOCAL_DATE;
            try (BufferedReader br = Files.newBufferedReader(expensesFile)) {
                String line; br.readLine(); // skip header
                while ((line = br.readLine()) != null) {
                    List<String> parts = parseCsv(line);
                    if (parts.size() < 5) continue;
                    if (!parts.get(0).equals(owner)) continue;
                    list.add(new Expense(LocalDate.parse(parts.get(1), df),
                            Double.parseDouble(parts.get(2)),
                            parts.get(3),
                            parts.get(4),
                            owner));
                }
            } catch (IOException ignored) {}
            return list;
        }

        
        void saveBudget(Budget b) {
            String row = String.join(",",
                    escape(b.owner),
                    b.month.toString(), // yyyy-MM
                    escape(b.category),
                    String.valueOf(b.limit)
            );
            
            List<String> lines = new ArrayList<>();
            try (BufferedReader br = Files.newBufferedReader(budgetsFile)) {
                String ln; lines.add(br.readLine()); // header
                while ((ln = br.readLine()) != null) {
                    List<String> p = parseCsv(ln);
                    if (p.size() < 4) continue;
                    if (p.get(0).equals(b.owner) && p.get(1).equals(b.month.toString()) && p.get(2).equals(b.category)) {
                        // skip -> replaced
                    } else lines.add(ln);
                }
            } catch (IOException ignored) {}
            lines.add(row);
            try { Files.write(budgetsFile, String.join("\n", lines).concat("\n").getBytes()); }
            catch (IOException e) { throw new RuntimeException(e); }
        }

        List<Budget> loadBudgets(String owner) {
            List<Budget> out = new ArrayList<>();
            try (BufferedReader br = Files.newBufferedReader(budgetsFile)) {
                String ln; br.readLine(); // header
                while ((ln = br.readLine()) != null) {
                    List<String> p = parseCsv(ln);
                    if (p.size() < 4) continue;
                    if (!p.get(0).equals(owner)) continue;
                    out.add(new Budget(YearMonth.parse(p.get(1)), p.get(2), Double.parseDouble(p.get(3)), owner));
                }
            } catch (IOException ignored) {}
            return out;
        }

        
        private static String escape(String s) {
            if (s.contains(",") || s.contains("\"")) {
                return "\"" + s.replace("\"", "\"\"") + "\"";
            }
            return s;
        }
        private static List<String> parseCsv(String line) {
            List<String> out = new ArrayList<>();
            boolean inQ = false; StringBuilder cur = new StringBuilder();
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (inQ) {
                    if (c == '"') {
                        if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                        else inQ = false;
                    } else cur.append(c);
                } else {
                    if (c == ',') { out.add(cur.toString()); cur.setLength(0); }
                    else if (c == '"') { inQ = true; }
                    else cur.append(c);
                }
            }
            out.add(cur.toString());
            return out;
        }
    }

    
    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final DataStore store;

    private String currentUser;

    
    private final DefaultTableModel expenseModel = new DefaultTableModel(
            new String[]{"Date", "Amount", "Category", "Description"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable expenseTable = new JTable(expenseModel);
    private final JComboBox<String> monthFilter = new JComboBox<>();

    
    private final ChartPanel chartPanel = new ChartPanel();

    
    private final String[] CATEGORIES = new String[]{"Food","Transport","Entertainment","Bills","Health","Education","Shopping","Other"};

    public ExpenseTrackerApp() {
        super("Expense Tracker (Single File)");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(980, 640);
        setLocationRelativeTo(null);

        Path dataDir = Paths.get(System.getProperty("user.home"), ".expense-tracker-simple");
        this.store = new DataStore(dataDir);

        root.add(buildAuthPanel(), "auth");
        root.add(buildAppPanel(), "app");
        add(root);
        cards.show(root, "auth");
    }

    
    private JPanel buildAuthPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        JPanel card = new JPanel(new GridBagLayout());
        card.setBorder(new EmptyBorder(24,24,24,24));
        card.setPreferredSize(new Dimension(420, 300));

        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(8,8,8,8);
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.gridx = 0; gc.gridy = 0; gc.gridwidth = 2;

        JLabel title = new JLabel("Expense Tracker – Login / Register", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        card.add(title, gc);

        JTextField user = new JTextField();
        JPasswordField pass = new JPasswordField();
        gc.gridy++; gc.gridwidth = 1;
        card.add(new JLabel("Username"), gc);
        gc.gridx = 1; card.add(user, gc);

        gc.gridx = 0; gc.gridy++;
        card.add(new JLabel("Password"), gc);
        gc.gridx = 1; card.add(pass, gc);

        JButton login = new JButton("Login");
        JButton reg   = new JButton("Register");
        gc.gridx = 0; gc.gridy++; card.add(login, gc);
        gc.gridx = 1; card.add(reg, gc);

        login.addActionListener(e -> {
            String u = user.getText().trim();
            String ptxt = new String(pass.getPassword());
            if (u.isEmpty() || ptxt.isEmpty()) { toast("Fill username & password"); return; }
            User uobj = store.getUser(u);
            if (uobj != null && Objects.equals(uobj.password, ptxt)) {
                currentUser = u;
                loadUserDataToUI();
                cards.show(root, "app");
            } else {
                toast("Invalid credentials.");
            }
        });

        reg.addActionListener(e -> {
            String u = user.getText().trim();
            String ptxt = new String(pass.getPassword());
            if (u.isEmpty() || ptxt.isEmpty()) { toast("Fill username & password"); return; }
            if (store.register(u, ptxt)) {
                toast("Registered! Now login.");
            } else toast("Registration failed (username exists?)");
        });

        p.add(card);
        return p;
    }

    
    private JPanel buildAppPanel() {
        JTabbedPane tabs = new JTabbedPane();

        tabs.add("Dashboard", buildDashboard());
        tabs.add("Add Expense", buildAddExpense());
        tabs.add("Budgets", buildBudgets());
        tabs.add("All Expenses", buildAllExpenses());
        tabs.add("Reports", buildReports());

        JPanel topBar = new JPanel(new BorderLayout());
        JButton logout = new JButton("Logout");
        logout.addActionListener(e -> { currentUser = null; cards.show(root, "auth"); });
        JLabel hello = new JLabel(" Welcome, ");
        topBar.add(hello, BorderLayout.WEST);
        topBar.add(logout, BorderLayout.EAST);
        topBar.setBorder(new EmptyBorder(6,8,6,8));

        JPanel wrap = new JPanel(new BorderLayout());
        wrap.add(topBar, BorderLayout.NORTH);
        wrap.add(tabs, BorderLayout.CENTER);
        return wrap;
    }

    
    private JPanel buildDashboard() {
        JPanel p = new JPanel(new BorderLayout(10,10));
        p.setBorder(new EmptyBorder(12,12,12,12));

        JPanel north = new JPanel(new FlowLayout(FlowLayout.LEFT));
        north.add(new JLabel("Select Month:"));
        monthFilter.setPreferredSize(new Dimension(160, 28));
        north.add(monthFilter);
        JButton refresh = new JButton("Refresh");
        north.add(refresh);
        p.add(north, BorderLayout.NORTH);

        chartPanel.setPreferredSize(new Dimension(600, 360));
        p.add(chartPanel, BorderLayout.CENTER);

        JLabel hint = new JLabel("Tip: Add expenses and set budgets. The chart shows total by category for the selected month.");
        hint.setBorder(new EmptyBorder(6,0,0,0));
        p.add(hint, BorderLayout.SOUTH);

        refresh.addActionListener(e -> refreshChart());
        monthFilter.addActionListener(e -> refreshChart());
        return p;
    }

    private JPanel buildAddExpense() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(new EmptyBorder(18,18,18,18));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(8,8,8,8);
        gc.fill = GridBagConstraints.HORIZONTAL;

        JTextField date = new JTextField(LocalDate.now().toString());
        JTextField amount = new JTextField();
        JComboBox<String> cat = new JComboBox<>(CATEGORIES);
        JTextField desc = new JTextField();

        int y = 0;
        gc.gridx=0; gc.gridy=y; form.add(new JLabel("Date (yyyy-MM-dd)"), gc);
        gc.gridx=1; form.add(date, gc); y++;

        gc.gridx=0; gc.gridy=y; form.add(new JLabel("Amount"), gc);
        gc.gridx=1; form.add(amount, gc); y++;

        gc.gridx=0; gc.gridy=y; form.add(new JLabel("Category"), gc);
        gc.gridx=1; form.add(cat, gc); y++;

        gc.gridx=0; gc.gridy=y; form.add(new JLabel("Description"), gc);
        gc.gridx=1; form.add(desc, gc); y++;

        JButton add = new JButton("Add Expense");
        gc.gridx=0; gc.gridy=y; gc.gridwidth=2; form.add(add, gc);

        add.addActionListener(e -> {
            try {
                LocalDate d = LocalDate.parse(date.getText().trim());
                double amt = Double.parseDouble(amount.getText().trim());
                String c = Objects.toString(cat.getSelectedItem(), "Other");
                String ds = desc.getText().trim();
                store.addExpense(new Expense(d, amt, c, ds, currentUser));
                toast("Expense added!");
                amount.setText("");
                desc.setText("");
                loadUserDataToUI();
            } catch (Exception ex) {
                toast("Invalid input. Use date like 2025-08-31, amount as number.");
            }
        });

        return form;
    }

    private JPanel buildBudgets() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(new EmptyBorder(18,18,18,18));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(8,8,8,8);
        gc.fill = GridBagConstraints.HORIZONTAL;

        JComboBox<String> month = new JComboBox<>();
        JComboBox<String> cat = new JComboBox<>(CATEGORIES);
        JTextField limit = new JTextField();

        int y=0;
        gc.gridx=0; gc.gridy=y; p.add(new JLabel("Month (yyyy-MM)"), gc);
        gc.gridx=1; p.add(month, gc); y++;

        gc.gridx=0; gc.gridy=y; p.add(new JLabel("Category"), gc);
        gc.gridx=1; p.add(cat, gc); y++;

        gc.gridx=0; gc.gridy=y; p.add(new JLabel("Limit"), gc);
        gc.gridx=1; p.add(limit, gc); y++;

        JButton save = new JButton("Save/Update Budget");
        gc.gridx=0; gc.gridy=y; gc.gridwidth=2; p.add(save, gc);

        JTextArea view = new JTextArea(10, 40);
        view.setEditable(false);
        JScrollPane sp = new JScrollPane(view);
        gc.gridy++; gc.gridwidth=2; p.add(sp, gc);

        save.addActionListener(e -> {
            try {
                YearMonth ym = YearMonth.parse(Objects.toString(month.getSelectedItem()));
                String c = Objects.toString(cat.getSelectedItem());
                double lim = Double.parseDouble(limit.getText().trim());
                store.saveBudget(new Budget(ym, c, lim, currentUser));
                toast("Budget saved!");
                view.setText(budgetsText());
            } catch (Exception ex) { toast("Invalid month (yyyy-MM) or number."); }
        });

        
        p.addHierarchyListener(ev -> {
            if ((ev.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && p.isShowing()) {
                month.removeAllItems();
                // last 12 months
                YearMonth now = YearMonth.now();
                for (int i=0;i<12;i++) month.addItem(now.minusMonths(i).toString());
                view.setText(budgetsText());
            }
        });

        return p;
    }

    private JPanel buildAllExpenses() {
        JPanel p = new JPanel(new BorderLayout(8,8));
        p.setBorder(new EmptyBorder(12,12,12,12));
        p.add(new JScrollPane(expenseTable), BorderLayout.CENTER);

        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton del = new JButton("Delete Selected");
        south.add(del);
        p.add(south, BorderLayout.SOUTH);

        del.addActionListener(e -> {
            int row = expenseTable.getSelectedRow();
            if (row < 0) { toast("Select a row to delete"); return; }
            
            String date = expenseModel.getValueAt(row,0).toString();
            String amt  = expenseModel.getValueAt(row,1).toString();
            String cat  = expenseModel.getValueAt(row,2).toString();
            String desc = expenseModel.getValueAt(row,3).toString();

            try {
                Path f = store.expensesFile;
                List<String> lines = Files.readAllLines(f);
                List<String> keep = new ArrayList<>();
                keep.add(lines.get(0)); // header
                for (int i=1;i<lines.size();i++) {
                    List<String> p2 = DataStore.parseCsv(lines.get(i));
                    if (p2.size()<5) continue;
                    boolean match = p2.get(0).equals(currentUser)
                            && p2.get(1).equals(date)
                            && p2.get(2).equals(amt)
                            && p2.get(3).equals(cat)
                            && p2.get(4).equals(desc);
                    if (!match) keep.add(lines.get(i));
                }
                Files.write(f, String.join("\n", keep).concat("\n").getBytes());
                loadUserDataToUI();
                toast("Deleted!");
            } catch (IOException ex) { toast("Delete failed: " + ex.getMessage()); }
        });

        return p;
    }

    private JPanel buildReports() {
        JPanel p = new JPanel(new BorderLayout(8,8));
        p.setBorder(new EmptyBorder(12,12,12,12));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JComboBox<String> month = new JComboBox<>();
        JButton show = new JButton("Show");
        top.add(new JLabel("Month:"));
        top.add(month);
        top.add(show);
        p.add(top, BorderLayout.NORTH);

        JTextArea report = new JTextArea(18, 60);
        report.setEditable(false);
        p.add(new JScrollPane(report), BorderLayout.CENTER);

        p.addHierarchyListener(ev -> {
            if ((ev.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && p.isShowing()) {
                month.removeAllItems();
                YearMonth now = YearMonth.now();
                for (int i=0;i<12;i++) month.addItem(now.minusMonths(i).toString());
            }
        });

        show.addActionListener(e -> {
            YearMonth ym = YearMonth.parse(Objects.toString(month.getSelectedItem(), YearMonth.now().toString()));
            List<Expense> exps = store.loadExpenses(currentUser).stream()
                    .filter(x -> YearMonth.from(x.date).equals(ym))
                    .collect(Collectors.toList());

            double total = exps.stream().mapToDouble(x->x.amount).sum();
            Map<String, Double> byCat = new TreeMap<>();
            for (Expense x: exps) byCat.merge(x.category, x.amount, Double::sum);

            StringBuilder sb = new StringBuilder();
            sb.append("Report for ").append(ym).append(" (User: ").append(currentUser).append(")\n");
            sb.append("Total expenses: ").append(total).append("\n\n");
            sb.append(String.format("%-18s %12s%n", "Category", "Amount"));
            sb.append("-------------------------------------------\n");
            for (Map.Entry<String,Double> en: byCat.entrySet()) {
                sb.append(String.format("%-18s %12.2f%n", en.getKey(), en.getValue()));
            }
            sb.append("\nBudgets & status:\n");
            List<Budget> budgets = store.loadBudgets(currentUser).stream()
                    .filter(b -> b.month.equals(ym)).collect(Collectors.toList());
            for (Budget b: budgets) {
                double used = byCat.getOrDefault(b.category, 0.0);
                sb.append(String.format(" - %-12s limit: %.2f, used: %.2f, left: %.2f%n",
                        b.category, b.limit, used, (b.limit - used)));
            }
            report.setText(sb.toString());
        });

        return p;
    }

    
    private void loadUserDataToUI() {
        
        expenseModel.setRowCount(0);
        List<Expense> exps = store.loadExpenses(currentUser);
        exps.sort(Comparator.comparing(e -> e.date));
        for (Expense e: exps) {
            expenseModel.addRow(new Object[]{e.date.toString(), e.amount, e.category, e.description});
        }
        
        Set<YearMonth> months = exps.stream().map(x -> YearMonth.from(x.date)).collect(Collectors.toCollection(TreeSet::new)).descendingSet();
        monthFilter.removeAllItems();
        if (months.isEmpty()) {
            YearMonth now = YearMonth.now();
            for (int i=0;i<6;i++) monthFilter.addItem(now.minusMonths(i).toString());
        } else for (YearMonth m: months) monthFilter.addItem(m.toString());
        refreshChart();
    }

    private String budgetsText() {
        List<Budget> bs = store.loadBudgets(currentUser);
        bs.sort(Comparator.comparing((Budget b)->b.month).thenComparing(b->b.category));
        StringBuilder sb = new StringBuilder("Your Budgets:\n");
        for (Budget b: bs) sb.append(String.format("%s  %-12s  %.2f%n", b.month, b.category, b.limit));
        return sb.toString();
    }

    private void refreshChart() {
        String sel = (String) monthFilter.getSelectedItem();
        YearMonth ym = null;
        try { ym = sel == null ? YearMonth.now() : YearMonth.parse(sel); } catch (Exception ignored) { ym = YearMonth.now(); }

        Map<String, Double> byCat = new LinkedHashMap<>();
        for (String c : CATEGORIES) byCat.put(c, 0.0);
        for (Expense e: store.loadExpenses(currentUser)) {
            if (YearMonth.from(e.date).equals(ym)) byCat.merge(e.category, e.amount, Double::sum);
        }
        
        Map<String, Double> budget = new HashMap<>();
        for (Budget b: store.loadBudgets(currentUser)) {
            if (b.month.equals(ym)) budget.put(b.category, b.limit);
        }
        chartPanel.setData(ym, byCat, budget);
    }

    private void toast(String msg) { JOptionPane.showMessageDialog(this, msg); }

    
    static class ChartPanel extends JPanel {
        private YearMonth month = YearMonth.now();
        private Map<String, Double> values = Collections.emptyMap();
        private Map<String, Double> budgets = Collections.emptyMap();

        void setData(YearMonth m, Map<String, Double> vals, Map<String, Double> budgets) {
            this.month = m;
            this.values = vals;
            this.budgets = budgets;
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth(), h = getHeight();
            int pad = 50;
            int chartW = w - pad*2;
            int chartH = h - pad*2;

            
            String title = "Spending by Category for " + month;
            g2.setFont(getFont().deriveFont(Font.BOLD, 14f));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(title, (w - fm.stringWidth(title))/2, pad - 20);

            
            g2.drawLine(pad, h - pad, pad + chartW, h - pad);
            g2.drawLine(pad, h - pad, pad, pad);

            
            double max = 0;
            for (double v: values.values()) max = Math.max(max, v);
            for (double v: budgets.values()) max = Math.max(max, v);
            if (max <= 0) max = 100; // default scale

            int n = Math.max(values.size(), 1);
            int barW = Math.max(12, (chartW - 20) / n - 12);

            int i = 0;
            for (Map.Entry<String, Double> en: values.entrySet()) {
                int x = pad + 10 + i * (barW + 12);
                int barH = (int) Math.round((en.getValue() / max) * chartH);
                int y = h - pad - barH;

                
                g2.setColor(new Color(70,130,180));
                g2.fillRect(x, y, barW, barH);
                g2.setColor(Color.DARK_GRAY);
                g2.drawRect(x, y, barW, barH);

                
                Double bud = budgets.get(en.getKey());
                if (bud != null) {
                    int by = (int) Math.round(h - pad - (bud / max) * chartH);
                    g2.setColor(new Color(220,20,60));
                    g2.drawLine(x, by, x + barW, by);
                }

            
                g2.setColor(Color.BLACK);
                String lbl = en.getKey();
                int lw = g2.getFontMetrics().stringWidth(lbl);
                int lx = x + (barW - lw)/2;
                g2.drawString(lbl, lx, h - pad + 16);

                i++;
            }

            
            g2.setColor(new Color(70,130,180));
            g2.fillRect(w - pad - 160, pad - 14, 14, 14);
            g2.setColor(Color.BLACK);
            g2.drawString("Spending", w - pad - 140, pad - 2);

            g2.setColor(new Color(220,20,60));
            g2.drawLine(w - pad - 80, pad - 7, w - pad - 66, pad - 7);
            g2.setColor(Color.BLACK);
            g2.drawString("Budget", w - pad - 60, pad - 2);
        }
    }

    
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ExpenseTrackerApp().setVisible(true));
    }
}
