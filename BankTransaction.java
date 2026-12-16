import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class BankTransaction {
    private String txnId;
    private String type;          // DEPOSIT, WITHDRAWAL, TRANSFER
    private String fromAccount;
    private String toAccount;
    private double amount;
    private double balanceAfter;
    private String remarks;
    private String timestamp;

    public BankTransaction(String txnId, String type, String fromAccount, String toAccount,
                           double amount, double balanceAfter, String remarks) {
        this.txnId = txnId;
        this.type = type;
        this.fromAccount = fromAccount;
        this.toAccount = toAccount;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.remarks = remarks == null ? "" : remarks.trim();
        this.timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss"));
    }

    public String getTxnId() { return txnId; }
    public String getFromAccount() { return fromAccount; }
    public String getToAccount() { return toAccount; }
    public double getAmount() { return amount; }

    public String toJson() {
        return String.format(
            "{\"txnId\":\"%s\",\"type\":\"%s\",\"fromAccount\":\"%s\",\"toAccount\":\"%s\"," +
            "\"amount\":%.2f,\"balanceAfter\":%.2f,\"remarks\":\"%s\",\"timestamp\":\"%s\"}",
            escapeJson(txnId), escapeJson(type), escapeJson(fromAccount), escapeJson(toAccount),
            amount, balanceAfter, escapeJson(remarks), escapeJson(timestamp)
        );
    }

    private String escapeJson(String val) {
        if (val == null) return "";
        return val.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

