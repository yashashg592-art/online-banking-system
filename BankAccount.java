public class BankAccount {
    private String accountNo;
    private String holderName;
    private String accountType; // Savings, Current, Salary
    private double balance;
    private String email;
    private String phone;
    private boolean frozen;

    public BankAccount(String accountNo, String holderName, String accountType,
                       double initialBalance, String email, String phone) {
        this.accountNo = accountNo.toUpperCase().trim();
        this.holderName = holderName.trim();
        this.accountType = accountType.trim();
        this.balance = initialBalance;
        this.email = email.trim();
        this.phone = phone.trim();
        this.frozen = false;
    }

    // Getters & Setters (Encapsulation)
    public String getAccountNo() { return accountNo; }
    public String getHolderName() { return holderName; }
    public String getAccountType() { return accountType; }
    public synchronized double getBalance() { return balance; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public synchronized boolean isFrozen() { return frozen; }
    public synchronized void setFrozen(boolean frozen) { this.frozen = frozen; }

    // Computed Object Behavior: Account Tier based on Balance
    public synchronized String getAccountTier() {
        if (balance >= 200000) return "Platinum";
        if (balance >= 50000) return "Gold";
        return "Standard";
    }

    // Thread-Safe Atomic Deposit
    public synchronized double deposit(double amount) {
        if (frozen) throw new IllegalStateException("Account [" + accountNo + "] is currently frozen.");
        if (amount <= 0) throw new IllegalArgumentException("Deposit amount must be greater than zero.");
        this.balance += amount;
        return this.balance;
    }

    // Thread-Safe Atomic Withdrawal
    public synchronized double withdraw(double amount) {
        if (frozen) throw new IllegalStateException("Account [" + accountNo + "] is currently frozen.");
        if (amount <= 0) throw new IllegalArgumentException("Withdrawal amount must be greater than zero.");
        if (amount > this.balance) {
            throw new IllegalArgumentException("Insufficient balance in [" + accountNo + "]. Available: ₹" + String.format("%.2f", this.balance));
        }
        this.balance -= amount;
        return this.balance;
    }

    public synchronized String toJson() {
        return String.format(
            "{\"accountNo\":\"%s\",\"holderName\":\"%s\",\"accountType\":\"%s\",\"balance\":%.2f," +
            "\"email\":\"%s\",\"phone\":\"%s\",\"frozen\":%b,\"tier\":\"%s\"}",
            escapeJson(accountNo), escapeJson(holderName), escapeJson(accountType),
            balance, escapeJson(email), escapeJson(phone), frozen, escapeJson(getAccountTier())
        );
    }

    private String escapeJson(String val) {
        if (val == null) return "";
        return val.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

