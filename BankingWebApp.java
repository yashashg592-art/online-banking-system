import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class BankingWebApp {

    private static final Map<String, BankAccount> accountRegistry = new ConcurrentHashMap<>();
    private static final List<BankTransaction> transactionLedger = new CopyOnWriteArrayList<>();
    private static final List<NotificationAlert> notificationFeed = new CopyOnWriteArrayList<>();
    private static final AtomicInteger txnCounter = new AtomicInteger(1001);
    private static final AtomicInteger alertCounter = new AtomicInteger(5001);

    public static void main(String[] args) throws IOException {
        seedInitialBankingData();

        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/", new FrontendHandler());
        server.createContext("/api/accounts", new AccountApiHandler());
        server.createContext("/api/transactions", new TransactionApiHandler());
        server.createContext("/api/notifications", new NotificationApiHandler());

        server.setExecutor(null);
        System.out.println("====================================================");
        System.out.println(" Online Banking & Notification System is LIVE!");
        System.out.println(" Open in browser: http://localhost:" + port);
        System.out.println("====================================================");
        server.start();
    }

    private static void seedInitialBankingData() {
        BankAccount a1 = new BankAccount("AC1001", "Yashash Gowda N", "Savings", 125000.00, "yashash@amc.edu.in", "+91-98450-11223");
        BankAccount a2 = new BankAccount("AC1002", "Rohan Sharma", "Current", 285000.00, "rohan.biz@gmail.com", "+91-99001-44556");
        BankAccount a3 = new BankAccount("AC1003", "Ananya Rao", "Salary", 48500.00, "ananya.rao@tech.in", "+91-97412-77889");
        BankAccount a4 = new BankAccount("AC1004", "Karthik Hegde", "Savings", 1800.00, "karthik.h@yahoo.com", "+91-96112-33445");

        accountRegistry.put(a1.getAccountNo(), a1);
        accountRegistry.put(a2.getAccountNo(), a2);
        accountRegistry.put(a3.getAccountNo(), a3);
        accountRegistry.put(a4.getAccountNo(), a4);

        recordTransaction("DEPOSIT", "CASH-COUNTER", "AC1001", 25000.00, 125000.00, "Initial Opening Credit");
        dispatchNotification("AC1001", "SMS", "INFO", "Account Credited", "₹25,000.00 credited to AC1001. Avl Bal: ₹1,25,000.00");
        dispatchNotification("AC1004", "EMAIL", "WARNING", "Low Balance Alert", "Account AC1004 balance (₹1,800.00) is below ₹2,000 minimum threshold.");
    }

    private static BankTransaction recordTransaction(String type, String from, String to, double amount, double balAfter, String remarks) {
        String id = "TXN" + txnCounter.getAndIncrement();
        BankTransaction txn = new BankTransaction(id, type, from, to, amount, balAfter, remarks);
        transactionLedger.add(0, txn); // Latest first
        return txn;
    }

    private static void dispatchNotification(String accountNo, String channel, String severity, String title, String message) {
        String id = "ALT" + alertCounter.getAndIncrement();
        NotificationAlert alert = new NotificationAlert(id, accountNo, channel, severity, title, message);
        notificationFeed.add(0, alert); // Latest first
    }

    // =========================================================================
    // API 1: Accounts Management & Freeze Toggle (GET, POST, PUT)
    // =========================================================================
    static class AccountApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            try {
                if ("GET".equals(method)) {
                    List<BankAccount> list = accountRegistry.values().stream()
                        .sorted(Comparator.comparing(BankAccount::getAccountNo))
                        .collect(Collectors.toList());
                    String json = "[" + list.stream().map(BankAccount::toJson).collect(Collectors.joining(",")) + "]";
                    sendJson(exchange, 200, json);

                } else if ("POST".equals(method)) {
                    Map<String, String> data = parseParams(readStream(exchange.getRequestBody()));
                    String accNo = data.get("accountNo").toUpperCase().trim();
                    String name = data.get("holderName");
                    String type = data.get("accountType");
                    double balance = Double.parseDouble(data.get("balance"));
                    String email = data.get("email");
                    String phone = data.get("phone");

                    if (accNo.isEmpty() || name == null || name.trim().isEmpty()) {
                        throw new IllegalArgumentException("Account Number and Holder Name are required.");
                    }
                    if (balance < 0) throw new IllegalArgumentException("Initial deposit cannot be negative.");
                    if (accountRegistry.containsKey(accNo)) {
                        throw new IllegalArgumentException("Account [" + accNo + "] already exists!");
                    }

                    BankAccount acc = new BankAccount(accNo, name, type, balance, email, phone);
                    accountRegistry.put(accNo, acc);
                    recordTransaction("DEPOSIT", "OPENING", accNo, balance, balance, "New Account Opened");
                    dispatchNotification(accNo, "EMAIL", "INFO", "Welcome to SmartBank",
                        "Account " + accNo + " (" + type + ") activated with balance ₹" + String.format("%.2f", balance));
                    sendJson(exchange, 200, acc.toJson());

                } else if ("PUT".equals(method)) {
                    // Toggle Freeze/Unfreeze Security Lock
                    Map<String, String> params = parseParams(exchange.getRequestURI().getQuery());
                    String accNo = params.getOrDefault("accountNo", "").toUpperCase();
                    BankAccount acc = accountRegistry.get(accNo);
                    if (acc == null) throw new IllegalArgumentException("Account not found.");

                    boolean newState = !acc.isFrozen();
                    acc.setFrozen(newState);
                    dispatchNotification(accNo, "SECURITY", newState ? "CRITICAL" : "INFO",
                        newState ? "Account Frozen" : "Account Unfrozen",
                        "Security status for " + accNo + " changed to: " + (newState ? "FROZEN" : "ACTIVE"));
                    sendJson(exchange, 200, acc.toJson());
                } else {
                    sendJson(exchange, 405, "{\"error\":\"Method Not Allowed\"}");
                }
            } catch (Exception e) {
                sendJson(exchange, 400, "{\"error\":\"" + e.getMessage().replace("\"", "'") + "\"}");
            }
        }
    }

    // =========================================================================
    // API 2: Financial Transactions Engine (GET, POST)
    // =========================================================================
    static class TransactionApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            try {
                if ("GET".equals(method)) {
                    Map<String, String> params = parseParams(exchange.getRequestURI().getQuery());
                    String search = params.getOrDefault("search", "").toLowerCase();
                    String type = params.getOrDefault("type", "ALL");

                    List<BankTransaction> filtered = transactionLedger.stream()
                        .filter(t -> "ALL".equals(type) || t.toJson().contains("\"type\":\"" + type + "\""))
                        .filter(t -> search.isEmpty() ||
                                     t.getTxnId().toLowerCase().contains(search) ||
                                     t.getFromAccount().toLowerCase().contains(search) ||
                                     t.getToAccount().toLowerCase().contains(search))
                        .collect(Collectors.toList());

                    String json = "[" + filtered.stream().map(BankTransaction::toJson).collect(Collectors.joining(",")) + "]";
                    sendJson(exchange, 200, json);

                } else if ("POST".equals(method)) {
                    Map<String, String> data = parseParams(readStream(exchange.getRequestBody()));
                    String txnType = data.get("type").toUpperCase();
                    String fromAccNo = data.getOrDefault("fromAccount", "").toUpperCase().trim();
                    String toAccNo = data.getOrDefault("toAccount", "").toUpperCase().trim();
                    double amount = Double.parseDouble(data.get("amount"));
                    String remarks = data.getOrDefault("remarks", "Online Banking Txn");

                    if (amount <= 0) throw new IllegalArgumentException("Transaction amount must be positive.");

                    BankTransaction createdTxn;

                    if ("DEPOSIT".equals(txnType)) {
                        BankAccount target = accountRegistry.get(toAccNo);
                        if (target == null) throw new IllegalArgumentException("Target account [" + toAccNo + "] not found.");
                        double newBal = target.deposit(amount);
                        createdTxn = recordTransaction("DEPOSIT", "ONLINE-PORTAL", toAccNo, amount, newBal, remarks);
                        dispatchNotification(toAccNo, "SMS", "INFO", "Credit Alert",
                            "₹" + String.format("%.2f", amount) + " credited to " + toAccNo + ". Avl Bal: ₹" + String.format("%.2f", newBal));

                    } else if ("WITHDRAWAL".equals(txnType)) {
                        BankAccount source = accountRegistry.get(fromAccNo);
                        if (source == null) throw new IllegalArgumentException("Source account [" + fromAccNo + "] not found.");
                        double newBal = source.withdraw(amount);
                        createdTxn = recordTransaction("WITHDRAWAL", fromAccNo, "ATM/SELF", amount, newBal, remarks);
                        dispatchNotification(fromAccNo, "SMS", "INFO", "Debit Alert",
                            "₹" + String.format("%.2f", amount) + " debited from " + fromAccNo + ". Avl Bal: ₹" + String.format("%.2f", newBal));
                        checkThresholdAlerts(source, amount, newBal);

                    } else if ("TRANSFER".equals(txnType)) {
                        if (fromAccNo.equals(toAccNo)) throw new IllegalArgumentException("Cannot transfer to the same account.");
                        BankAccount source = accountRegistry.get(fromAccNo);
                        BankAccount target = accountRegistry.get(toAccNo);
                        if (source == null || target == null) throw new IllegalArgumentException("Invalid source or beneficiary account.");

                        // Deadlock-free lock ordering by Account ID
                        BankAccount firstLock = fromAccNo.compareTo(toAccNo) < 0 ? source : target;
                        BankAccount secondLock = fromAccNo.compareTo(toAccNo) < 0 ? target : source;

                        synchronized (firstLock) {
                            synchronized (secondLock) {
                                double srcBal = source.withdraw(amount);
                                double dstBal = target.deposit(amount);
                                createdTxn = recordTransaction("TRANSFER", fromAccNo, toAccNo, amount, srcBal, remarks);

                                dispatchNotification(fromAccNo, "PUSH", "INFO", "IMPS Transfer Sent",
                                    "Sent ₹" + String.format("%.2f", amount) + " to " + toAccNo + " (" + target.getHolderName() + "). Bal: ₹" + String.format("%.2f", srcBal));
                                dispatchNotification(toAccNo, "SMS", "INFO", "IMPS Transfer Received",
                                    "Received ₹" + String.format("%.2f", amount) + " from " + fromAccNo + " (" + source.getHolderName() + "). Bal: ₹" + String.format("%.2f", dstBal));
                                checkThresholdAlerts(source, amount, srcBal);
                            }
                        }
                    } else {
                        throw new IllegalArgumentException("Unsupported transaction type.");
                    }

                    sendJson(exchange, 200, createdTxn.toJson());
                } else {
                    sendJson(exchange, 405, "{\"error\":\"Method Not Allowed\"}");
                }
            } catch (Exception e) {
                sendJson(exchange, 400, "{\"error\":\"" + e.getMessage().replace("\"", "'") + "\"}");
            }
        }

        private void checkThresholdAlerts(BankAccount acc, double amount, double newBal) {
            if (amount >= 50000.0) {
                dispatchNotification(acc.getAccountNo(), "SECURITY", "CRITICAL", "High-Value Debit Warning",
                    "Large debit of ₹" + String.format("%.2f", amount) + " detected on " + acc.getAccountNo() + ". Report immediately if unauthorized.");
            }
            if (newBal < 2000.0) {
                dispatchNotification(acc.getAccountNo(), "EMAIL", "WARNING", "Low Minimum Balance",
                    "Balance in " + acc.getAccountNo() + " dropped to ₹" + String.format("%.2f", newBal) + " (Below ₹2,000 limit).");
            }
        }
    }

    // =========================================================================
    // API 3: Live Notification Feed (GET, DELETE)
    // =========================================================================
    static class NotificationApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            if ("GET".equals(method)) {
                String json = "[" + notificationFeed.stream().map(NotificationAlert::toJson).collect(Collectors.joining(",")) + "]";
                sendJson(exchange, 200, json);
            } else if ("DELETE".equals(method)) {
                notificationFeed.clear();
                sendJson(exchange, 200, "{\"status\":\"cleared\"}");
            } else {
                sendJson(exchange, 405, "{\"error\":\"Method Not Allowed\"}");
            }
        }
    }

    private static String readStream(InputStream is) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] data = new byte[1024];
        int nRead;
        while ((nRead = is.read(data, 0, data.length)) != -1) {
            buffer.write(data, 0, nRead);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseParams(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null || query.isEmpty()) return map;
        for (String param : query.split("&")) {
            String[] pair = param.split("=", 2);
            if (pair.length == 2) {
                try {
                    map.put(URLDecoder.decode(pair[0], "UTF-8"), URLDecoder.decode(pair[1], "UTF-8"));
                } catch (Exception ignored) {}
            }
        }
        return map;
    }

    private static void sendJson(HttpExchange exchange, int code, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    // =========================================================================
    // FRONTEND UI: Core Banking Portal, Ledger & Real-Time Notification Stream
    // =========================================================================
    static class FrontendHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            byte[] bytes = getHtmlPage().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }

        private String getHtmlPage() {
            return "<!DOCTYPE html>\n"
                + "<html lang=\"en\">\n"
                + "<head>\n"
                + "    <meta charset=\"UTF-8\">\n"
                + "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n"
                + "    <title>Online Banking Transaction & Notification System (Java OOP)</title>\n"
                + "    <style>\n"
                + "        :root { --primary: #1d4ed8; --primary-dark: #1e3a8a; --bg: #f1f5f9; --card: #ffffff; --text: #0f172a; --muted: #64748b; --border: #e2e8f0; --success: #15803d; --danger: #b91c1c; }\n"
                + "        * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; }\n"
                + "        body { background: var(--bg); color: var(--text); padding: 20px; }\n"
                + "        .container { max-width: 1320px; margin: 0 auto; }\n"
                + "        header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px; flex-wrap: wrap; gap: 12px; }\n"
                + "        h1 { font-size: 1.55rem; }\n"
                + "        .badge { background: #dbeafe; color: var(--primary-dark); padding: 5px 12px; border-radius: 999px; font-size: 0.8rem; font-weight: 600; }\n"
                + "        .stats-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 14px; margin-bottom: 20px; }\n"
                + "        .stat-card { background: var(--card); padding: 16px; border-radius: 10px; border: 1px solid var(--border); }\n"
                + "        .stat-card h3 { font-size: 0.78rem; color: var(--muted); text-transform: uppercase; letter-spacing: 0.04em; }\n"
                + "        .stat-card .val { font-size: 1.65rem; font-weight: 700; margin-top: 5px; color: var(--primary); }\n"
                + "        .layout { display: grid; grid-template-columns: 350px 1fr 340px; gap: 20px; align-items: start; }\n"
                + "        @media (max-width: 1120px) { .layout { grid-template-columns: 1fr; } }\n"
                + "        .panel { background: var(--card); padding: 18px; border-radius: 10px; border: 1px solid var(--border); box-shadow: 0 1px 2px rgba(0,0,0,0.04); margin-bottom: 18px; }\n"
                + "        .panel h2 { font-size: 1.08rem; margin-bottom: 14px; padding-bottom: 8px; border-bottom: 1px solid var(--border); }\n"
                + "        .form-group { margin-bottom: 12px; }\n"
                + "        label { display: block; font-size: 0.82rem; font-weight: 600; margin-bottom: 4px; color: #334155; }\n"
                + "        input, select { width: 100%; padding: 8px 11px; border: 1px solid var(--border); border-radius: 6px; font-size: 0.9rem; }\n"
                + "        .btn { width: 100%; padding: 10px; border: none; border-radius: 6px; font-weight: 600; cursor: pointer; font-size: 0.92rem; }\n"
                + "        .btn-primary { background: var(--primary); color: white; }\n"
                + "        .btn-primary:hover { background: var(--primary-dark); }\n"
                + "        .btn-sm { padding: 4px 9px; font-size: 0.78rem; width: auto; border-radius: 4px; }\n"
                + "        .btn-freeze { background: #fef3c7; color: #b45309; }\n"
                + "        .btn-unfreeze { background: #dcfce7; color: #15803d; }\n"
                + "        table { width: 100%; border-collapse: collapse; font-size: 0.85rem; }\n"
                + "        th, td { text-align: left; padding: 9px 8px; border-bottom: 1px solid var(--border); }\n"
                + "        th { background: #f8fafc; font-weight: 600; color: #334155; }\n"
                + "        .pill { padding: 2px 8px; border-radius: 999px; font-size: 0.74rem; font-weight: 600; }\n"
                + "        .pill-green { background: #dcfce7; color: #15803d; }\n"
                + "        .pill-red { background: #fee2e2; color: #b91c1c; }\n"
                + "        .pill-blue { background: #dbeafe; color: #1d4ed8; }\n"
                + "        .notif-card { padding: 11px; border-radius: 8px; border-left: 4px solid var(--primary); background: #f8fafc; margin-bottom: 10px; font-size: 0.84rem; }\n"
                + "        .notif-WARN { border-left-color: #d97706; background: #fffbeb; }\n"
                + "        .notif-CRIT { border-left-color: #dc2626; background: #fef2f2; }\n"
                + "        .alert { padding: 9px 12px; border-radius: 6px; margin-bottom: 12px; font-size: 0.85rem; display: none; }\n"
                + "        .alert-error { background: #fee2e2; color: #991b1b; }\n"
                + "        .alert-success { background: #dcfce7; color: #166534; }\n"
                + "    </style>\n"
                + "</head>\n"
                + "<body>\n"
                + "<div class=\"container\">\n"
                + "    <header>\n"
                + "        <div>\n"
                + "            <h1>Online Banking Transaction & Notification System</h1>\n"
                + "            <p style=\"color: var(--muted); font-size: 0.88rem; margin-top: 3px;\">Atomic Fund Transfers &bull; Synchronized Account Objects &bull; Automated Multi-Channel Alerts</p>\n"
                + "        </div>\n"
                + "        <span class=\"badge\">Java OOP FinTech Case Study</span>\n"
                + "    </header>\n"
                + "    <div class=\"stats-grid\">\n"
                + "        <div class=\"stat-card\"><h3>Active Bank Accounts</h3><div class=\"val\" id=\"statAccounts\">0</div></div>\n"
                + "        <div class=\"stat-card\"><h3>Total Bank Liquidity</h3><div class=\"val\" id=\"statLiquidity\">₹0</div></div>\n"
                + "        <div class=\"stat-card\"><h3>Recorded Transactions</h3><div class=\"val\" id=\"statTxns\">0</div></div>\n"
                + "        <div class=\"stat-card\"><h3>Dispatched Alerts</h3><div class=\"val\" id=\"statAlerts\" style=\"color:#d97706;\">0</div></div>\n"
                + "    </div>\n"
                + "\n"
                + "    <div class=\"layout\">\n"
                + "        <!-- COLUMN 1: TRANSACTION & NEW ACCOUNT -->\n"
                + "        <div>\n"
                + "            <div class=\"panel\">\n"
                + "                <h2>Execute Banking Transaction</h2>\n"
                + "                <div id=\"txnAlert\" class=\"alert\"></div>\n"
                + "                <form id=\"txnForm\">\n"
                + "                    <div class=\"form-group\"><label>Transaction Type</label>\n"
                + "                        <select id=\"txnType\" onchange=\"toggleTxnFields()\">\n"
                + "                            <option value=\"TRANSFER\">Fund Transfer (IMPS/NEFT)</option>\n"
                + "                            <option value=\"DEPOSIT\">Cash / Online Deposit</option>\n"
                + "                            <option value=\"WITHDRAWAL\">ATM / Teller Withdrawal</option>\n"
                + "                        </select>\n"
                + "                    </div>\n"
                + "                    <div class=\"form-group\" id=\"fromGroup\"><label>From Account (Debit)</label><select id=\"fromAccount\"></select></div>\n"
                + "                    <div class=\"form-group\" id=\"toGroup\"><label>To Account (Credit)</label><select id=\"toAccount\"></select></div>\n"
                + "                    <div class=\"form-group\"><label>Amount (₹ INR)</label><input type=\"number\" id=\"txnAmount\" step=\"0.01\" min=\"1\" placeholder=\"e.g., 5000\" required></div>\n"
                + "                    <div class=\"form-group\"><label>Remarks / Reference</label><input type=\"text\" id=\"txnRemarks\" placeholder=\"e.g., Tuition Fee / Rent\" required></div>\n"
                + "                    <button type=\"submit\" class=\"btn btn-primary\">Process Transaction & Notify</button>\n"
                + "                </form>\n"
                + "            </div>\n"
                + "\n"
                + "            <div class=\"panel\">\n"
                + "                <h2>Open New BankAccount Object</h2>\n"
                + "                <div id=\"accAlert\" class=\"alert\"></div>\n"
                + "                <form id=\"accForm\">\n"
                + "                    <div class=\"form-group\"><label>Account Number</label><input type=\"text\" id=\"newAccNo\" placeholder=\"e.g., AC1005\" required></div>\n"
                + "                    <div class=\"form-group\"><label>Customer Full Name</label><input type=\"text\" id=\"newHolder\" placeholder=\"e.g., Meera Nair\" required></div>\n"
                + "                    <div class=\"form-group\"><label>Account Type</label>\n"
                + "                        <select id=\"newType\"><option value=\"Savings\">Savings</option><option value=\"Current\">Current</option><option value=\"Salary\">Salary</option></select>\n"
                + "                    </div>\n"
                + "                    <div class=\"form-group\"><label>Initial Deposit (₹)</label><input type=\"number\" id=\"newBal\" step=\"0.01\" min=\"0\" value=\"10000\" required></div>\n"
                + "                    <div class=\"form-group\"><label>Email & Mobile (For Alerts)</label>\n"
                + "                        <div style=\"display:grid; grid-template-columns:1fr 1fr; gap:6px;\">\n"
                + "                            <input type=\"email\" id=\"newEmail\" placeholder=\"Email\" required>\n"
                + "                            <input type=\"text\" id=\"newPhone\" placeholder=\"+91-98...\" required>\n"
                + "                        </div>\n"
                + "                    </div>\n"
                + "                    <button type=\"submit\" class=\"btn btn-primary\">Instantiate Account</button>\n"
                + "                </form>\n"
                + "            </div>\n"
                + "        </div>\n"
                + "\n"
                + "        <!-- COLUMN 2: ACCOUNTS & TRANSACTION LEDGER -->\n"
                + "        <div>\n"
                + "            <div class=\"panel\">\n"
                + "                <h2>Customer BankAccount Directory</h2>\n"
                + "                <div style=\"overflow-x:auto;\">\n"
                + "                    <table>\n"
                + "                        <thead><tr><th>Account</th><th>Holder & Contact</th><th>Type / Tier</th><th>Balance (₹)</th><th>Security</th></tr></thead>\n"
                + "                        <tbody id=\"accountsBody\"></tbody>\n"
                + "                    </table>\n"
                + "                </div>\n"
                + "            </div>\n"
                + "\n"
                + "            <div class=\"panel\">\n"
                + "                <div style=\"display:flex; justify-content:space-between; align-items:center; margin-bottom:12px;\">\n"
                + "                    <h2 style=\"border:none; margin:0; padding:0;\">Immutable Transaction Ledger</h2>\n"
                + "                    <button class=\"btn btn-sm btn-primary\" onclick=\"exportLedgerCSV()\">Export Statement CSV</button>\n"
                + "                </div>\n"
                + "                <div style=\"display:flex; gap:8px; margin-bottom:12px;\">\n"
                + "                    <input type=\"text\" id=\"searchTxn\" placeholder=\"Search TXN ID or Account...\" oninput=\"loadTransactions()\">\n"
                + "                    <select id=\"filterTxnType\" style=\"max-width:150px;\" onchange=\"loadTransactions()\">\n"
                + "                        <option value=\"ALL\">All Types</option>\n"
                + "                        <option value=\"TRANSFER\">Transfers</option>\n"
                + "                        <option value=\"DEPOSIT\">Deposits</option>\n"
                + "                        <option value=\"WITHDRAWAL\">Withdrawals</option>\n"
                + "                    </select>\n"
                + "                </div>\n"
                + "                <div style=\"overflow-x:auto;\">\n"
                + "                    <table>\n"
                + "                        <thead><tr><th>TXN ID</th><th>Type</th><th>From &rarr; To</th><th>Amount</th><th>Closing Bal</th><th>Time</th></tr></thead>\n"
                + "                        <tbody id=\"ledgerBody\"></tbody>\n"
                + "                    </table>\n"
                + "                </div>\n"
                + "            </div>\n"
                + "        </div>\n"
                + "\n"
                + "        <!-- COLUMN 3: REAL-TIME NOTIFICATION DISPATCH STREAM -->\n"
                + "        <div class=\"panel\">\n"
                + "            <div style=\"display:flex; justify-content:space-between; align-items:center; margin-bottom:12px;\">\n"
                + "                <h2 style=\"border:none; margin:0; padding:0;\">Live Notification Feed</h2>\n"
                + "                <button class=\"btn btn-sm\" style=\"background:#e2e8f0;\" onclick=\"clearAlerts()\">Clear</button>\n"
                + "            </div>\n"
                + "            <div id=\"notifContainer\" style=\"max-height:680px; overflow-y:auto;\"></div>\n"
                + "        </div>\n"
                + "    </div>\n"
                + "</div>\n"
                + "<script>\n"
                + "    let ledgerCache = [];\n"
                + "    function toggleTxnFields() {\n"
                + "        const type = document.getElementById('txnType').value;\n"
                + "        document.getElementById('fromGroup').style.display = (type === 'DEPOSIT') ? 'none' : 'block';\n"
                + "        document.getElementById('toGroup').style.display = (type === 'WITHDRAWAL') ? 'none' : 'block';\n"
                + "    }\n"
                + "    async function refreshAll() {\n"
                + "        await loadAccounts();\n"
                + "        await loadTransactions();\n"
                + "        await loadNotifications();\n"
                + "    }\n"
                + "    async function loadAccounts() {\n"
                + "        const res = await fetch('/api/accounts');\n"
                + "        const list = await res.json();\n"
                + "        document.getElementById('statAccounts').innerText = list.length;\n"
                + "        const totalLiq = list.reduce((sum, a) => sum + a.balance, 0);\n"
                + "        document.getElementById('statLiquidity').innerText = '₹' + totalLiq.toLocaleString('en-IN', {minimumFractionDigits:2});\n"
                + "\n"
                + "        const opts = list.map(a => '<option value=\"' + a.accountNo + '\">' + a.accountNo + ' - ' + a.holderName + ' (₹' + a.balance.toFixed(0) + ')</option>').join('');\n"
                + "        document.getElementById('fromAccount').innerHTML = opts;\n"
                + "        document.getElementById('toAccount').innerHTML = opts;\n"
                + "        if (list.length > 1) document.getElementById('toAccount').selectedIndex = 1;\n"
                + "\n"
                + "        document.getElementById('accountsBody').innerHTML = list.map(a => '<tr>'\n"
                + "            + '<td><strong>' + a.accountNo + '</strong></td>'\n"
                + "            + '<td>' + a.holderName + '<br><small style=\"color:#64748b\">' + a.phone + '</small></td>'\n"
                + "            + '<td>' + a.accountType + ' <span class=\"pill pill-blue\">' + a.tier + '</span></td>'\n"
                + "            + '<td><strong>₹' + a.balance.toLocaleString('en-IN', {minimumFractionDigits:2}) + '</strong></td>'\n"
                + "            + '<td><button class=\"btn btn-sm ' + (a.frozen ? 'btn-unfreeze' : 'btn-freeze') + '\" onclick=\"toggleFreeze(\\'' + a.accountNo + '\\')\">'\n"
                + "            + (a.frozen ? 'Unfreeze' : 'Freeze') + '</button></td>'\n"
                + "            + '</tr>').join('');\n"
                + "    }\n"
                + "    async function loadTransactions() {\n"
                + "        const search = encodeURIComponent(document.getElementById('searchTxn').value);\n"
                + "        const type = encodeURIComponent(document.getElementById('filterTxnType').value);\n"
                + "        const res = await fetch('/api/transactions?search=' + search + '&type=' + type);\n"
                + "        ledgerCache = await res.json();\n"
                + "        document.getElementById('statTxns').innerText = ledgerCache.length;\n"
                + "        document.getElementById('ledgerBody').innerHTML = ledgerCache.map(t => '<tr>'\n"
                + "            + '<td><strong>' + t.txnId + '</strong></td>'\n"
                + "            + '<td><span class=\"pill ' + (t.type === 'DEPOSIT' ? 'pill-green' : (t.type === 'WITHDRAWAL' ? 'pill-red' : 'pill-blue')) + '\">' + t.type + '</span></td>'\n"
                + "            + '<td>' + t.fromAccount + ' &rarr; ' + t.toAccount + '<br><small style=\"color:#64748b\">' + t.remarks + '</small></td>'\n"
                + "            + '<td><strong>₹' + t.amount.toLocaleString('en-IN', {minimumFractionDigits:2}) + '</strong></td>'\n"
                + "            + '<td>₹' + t.balanceAfter.toLocaleString('en-IN', {minimumFractionDigits:2}) + '</td>'\n"
                + "            + '<td><small>' + t.timestamp + '</small></td>'\n"
                + "            + '</tr>').join('');\n"
                + "    }\n"
                + "    async function loadNotifications() {\n"
                + "        const res = await fetch('/api/notifications');\n"
                + "        const alerts = await res.json();\n"
                + "        document.getElementById('statAlerts').innerText = alerts.length;\n"
                + "        document.getElementById('notifContainer').innerHTML = alerts.map(n => {\n"
                + "            const cls = n.severity === 'CRITICAL' ? 'notif-CRIT' : (n.severity === 'WARNING' ? 'notif-WARN' : '');\n"
                + "            return '<div class=\"notif-card ' + cls + '\">'\n"
                + "                + '<div style=\"display:flex; justify-content:space-between; margin-bottom:4px;\">'\n"
                + "                + '<strong>[' + n.channel + '] ' + n.title + '</strong>'\n"
                + "                + '<small style=\"color:#64748b\">' + n.timestamp + '</small></div>'\n"
                + "                + '<p style=\"color:#334155; line-height:1.35;\">' + n.message + '</p></div>';\n"
                + "        }).join('');\n"
                + "    }\n"
                + "    document.getElementById('txnForm').addEventListener('submit', async (e) => {\n"
                + "        e.preventDefault();\n"
                + "        const params = new URLSearchParams({\n"
                + "            type: document.getElementById('txnType').value,\n"
                + "            fromAccount: document.getElementById('fromAccount').value,\n"
                + "            toAccount: document.getElementById('toAccount').value,\n"
                + "            amount: document.getElementById('txnAmount').value,\n"
                + "            remarks: document.getElementById('txnRemarks').value\n"
                + "        });\n"
                + "        const res = await fetch('/api/transactions', { method: 'POST', headers: {'Content-Type':'application/x-www-form-urlencoded'}, body: params.toString() });\n"
                + "        const data = await res.json();\n"
                + "        showBanner('txnAlert', res.ok ? 'Transaction ' + data.txnId + ' completed & alert dispatched!' : data.error, !res.ok);\n"
                + "        if (res.ok) { document.getElementById('txnAmount').value = ''; refreshAll(); }\n"
                + "    });\n"
                + "    document.getElementById('accForm').addEventListener('submit', async (e) => {\n"
                + "        e.preventDefault();\n"
                + "        const params = new URLSearchParams({\n"
                + "            accountNo: document.getElementById('newAccNo').value,\n"
                + "            holderName: document.getElementById('newHolder').value,\n"
                + "            accountType: document.getElementById('newType').value,\n"
                + "            balance: document.getElementById('newBal').value,\n"
                + "            email: document.getElementById('newEmail').value,\n"
                + "            phone: document.getElementById('newPhone').value\n"
                + "        });\n"
                + "        const res = await fetch('/api/accounts', { method: 'POST', headers: {'Content-Type':'application/x-www-form-urlencoded'}, body: params.toString() });\n"
                + "        const data = await res.json();\n"
                + "        showBanner('accAlert', res.ok ? 'Account ' + data.accountNo + ' instantiated!' : data.error, !res.ok);\n"
                + "        if (res.ok) { document.getElementById('accForm').reset(); refreshAll(); }\n"
                + "    });\n"
                + "    async function toggleFreeze(accNo) {\n"
                + "        await fetch('/api/accounts?accountNo=' + encodeURIComponent(accNo), { method: 'PUT' });\n"
                + "        refreshAll();\n"
                + "    }\n"
                + "    async function clearAlerts() {\n"
                + "        await fetch('/api/notifications', { method: 'DELETE' });\n"
                + "        loadNotifications();\n"
                + "    }\n"
                + "    function showBanner(id, msg, isErr) {\n"
                + "        const el = document.getElementById(id);\n"
                + "        el.innerText = msg;\n"
                + "        el.className = 'alert ' + (isErr ? 'alert-error' : 'alert-success');\n"
                + "        el.style.display = 'block';\n"
                + "        setTimeout(() => el.style.display = 'none', 3500);\n"
                + "    }\n"
                + "    function exportLedgerCSV() {\n"
                + "        let csv = 'TxnID,Type,FromAccount,ToAccount,AmountINR,ClosingBalanceINR,Remarks,Timestamp\\n';\n"
                + "        ledgerCache.forEach(t => {\n"
                + "            csv += '\"' + t.txnId + '\",\"' + t.type + '\",\"' + t.fromAccount + '\",\"' + t.toAccount + '\",' + t.amount + ',' + t.balanceAfter + ',\"' + t.remarks + '\",\"' + t.timestamp + '\"\\n';\n"
                + "        });\n"
                + "        const blob = new Blob([csv], { type: 'text/csv' });\n"
                + "        const a = document.createElement('a');\n"
                + "        a.href = URL.createObjectURL(blob);\n"
                + "        a.download = 'banking_statement_ledger.csv';\n"
                + "        a.click();\n"
                + "    }\n"
                + "    refreshAll();\n"
                + "</script>\n"
                + "</body>\n"
                + "</html>";
        }
    }
}

