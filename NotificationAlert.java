import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class NotificationAlert {
    private String alertId;
    private String accountNo;
    private String channel;   // SMS, EMAIL, PUSH, SECURITY
    private String severity;  // INFO, WARNING, CRITICAL
    private String title;
    private String message;
    private String timestamp;

    public NotificationAlert(String alertId, String accountNo, String channel,
                             String severity, String title, String message) {
        this.alertId = alertId;
        this.accountNo = accountNo;
        this.channel = channel;
        this.severity = severity;
        this.title = title;
        this.message = message;
        this.timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
    }

    public String toJson() {
        return String.format(
            "{\"alertId\":\"%s\",\"accountNo\":\"%s\",\"channel\":\"%s\",\"severity\":\"%s\"," +
            "\"title\":\"%s\",\"message\":\"%s\",\"timestamp\":\"%s\"}",
            escapeJson(alertId), escapeJson(accountNo), escapeJson(channel),
            escapeJson(severity), escapeJson(title), escapeJson(message), escapeJson(timestamp)
        );
    }

    private String escapeJson(String val) {
        if (val == null) return "";
        return val.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

