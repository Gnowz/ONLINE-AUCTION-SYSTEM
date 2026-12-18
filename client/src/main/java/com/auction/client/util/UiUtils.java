package com.auction.client.util;

import com.auction.client.app.ClientContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

public final class UiUtils {
    public static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.##");
    private static final DateTimeFormatter DATE_PATTERN = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final DateTimeFormatter TIME_PATTERN = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATETIME_PATTERN =
            DateTimeFormatter.ofPattern("dd/MM/uuuu · HH:mm").withLocale(Locale.ENGLISH);
    private static final DateTimeFormatter DATETIME_SEC_PATTERN =
            DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss").withLocale(Locale.ENGLISH);

    private UiUtils() {
    }

    public static ZoneId activeZone() {
        try {
            return ClientContext.isInitialized()
                    ? ClientContext.get().config().getTimezone()
                    : VIETNAM_ZONE;
        } catch (RuntimeException ignored) {
            return VIETNAM_ZONE;
        }
    }

    public static String value(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return "";
        }
        JsonElement element = object.get(key);
        return element.isJsonPrimitive() ? element.getAsString() : element.toString();
    }

    public static boolean bool(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return false;
        }
        try {
            return object.get(key).getAsBoolean();
        } catch (RuntimeException ignored) {
            return "true".equalsIgnoreCase(value(object, key));
        }
    }

    public static int integer(JsonObject object, String key, int fallback) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return object.get(key).getAsInt();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    public static BigDecimal decimal(JsonObject object, String key) {
        try {
            String raw = value(object, key);
            return raw.isBlank() ? BigDecimal.ZERO : new BigDecimal(raw);
        } catch (RuntimeException exception) {
            return BigDecimal.ZERO;
        }
    }

    public static BigDecimal parsePositiveMoney(String rawInput) {
        if (rawInput == null) {
            throw new IllegalArgumentException("Enter a positive monetary amount.");
        }
        String normalized = rawInput.trim()
                .replace(",", "")
                .replace("_", "")
                .replace(" ", "");
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Enter a positive monetary amount.");
        }
        final BigDecimal amount;
        try {
            amount = new BigDecimal(normalized);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Enter a valid numeric amount in VND.");
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero.");
        }
        return amount;
    }

    public static String money(String value) {
        try {
            return MONEY.format(new BigDecimal(value)) + " VND";
        } catch (RuntimeException exception) {
            return "—";
        }
    }

    public static String money(BigDecimal value) {
        return value == null ? "—" : MONEY.format(value) + " VND";
    }

    public static String date(String value) {
        try {
            return DATETIME_PATTERN.withZone(activeZone()).format(Instant.parse(value));
        } catch (RuntimeException exception) {
            return "—";
        }
    }

    public static String dateWithSeconds(String value) {
        try {
            return DATETIME_SEC_PATTERN.withZone(activeZone()).format(Instant.parse(value));
        } catch (RuntimeException exception) {
            return "—";
        }
    }

    public static Instant localVietnamToUtc(LocalDate date, LocalTime time, ZoneId zone) {
        if (date == null || time == null) {
            throw new IllegalArgumentException("Date and time are required.");
        }
        ZoneId effectiveZone = zone == null ? VIETNAM_ZONE : zone;
        return LocalDateTime.of(date, time).atZone(effectiveZone).toInstant();
    }

    public static LocalDate parseVietnamDate(String ddMmYyyy) {
        if (ddMmYyyy == null || ddMmYyyy.isBlank()) {
            throw new IllegalArgumentException("Enter date in dd/MM/yyyy format.");
        }
        return LocalDate.parse(ddMmYyyy.trim(), DATE_PATTERN);
    }

    public static LocalTime parse24HourTime(String hhMm) {
        String trimmed = hhMm == null ? "" : hhMm.trim();
        if (!trimmed.matches("(?:[01]\\d|2[0-3]):[0-5]\\d")) {
            throw new IllegalArgumentException("Enter time in 24-hour HH:mm format (e.g. 20:30).");
        }
        return LocalTime.parse(trimmed, TIME_PATTERN);
    }

    public static String formatCountdown(String status, String startTimeIso, String endTimeIso) {
        String normalizedStatus = status == null ? "" : status.toUpperCase(Locale.ROOT);
        if ("FINISHED".equals(normalizedStatus) || "PAID".equals(normalizedStatus)) {
            return "Auction ended";
        }
        if ("CANCELED".equals(normalizedStatus)) {
            return "Canceled";
        }
        String targetIso = "RUNNING".equals(normalizedStatus) ? endTimeIso : startTimeIso;
        try {
            Instant target = Instant.parse(targetIso);
            long seconds = Math.max(0L, ChronoUnit.SECONDS.between(Instant.now(), target));
            long days = seconds / 86_400;
            long hours = (seconds % 86_400) / 3_600;
            long minutes = (seconds % 3_600) / 60;
            long secs = seconds % 60;
            String prefix = "OPEN".equals(normalizedStatus) ? "Starts in " : "";
            if (days > 0) {
                return prefix + String.format("%dd %02dh %02dm", days, hours, minutes);
            }
            return prefix + String.format("%02d:%02d:%02d", hours, minutes, secs);
        } catch (RuntimeException ignored) {
            return "Schedule unavailable";
        }
    }

    public static boolean isClosingSoon(String status, String endTimeIso, long thresholdSeconds) {
        if (!"RUNNING".equalsIgnoreCase(status)) {
            return false;
        }
        try {
            long remaining = ChronoUnit.SECONDS.between(Instant.now(), Instant.parse(endTimeIso));
            return remaining >= 0 && remaining <= thresholdSeconds;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /**
     * Wraps an existing {@link PasswordField} with a synchronized plain-text field and Show/Hide button.
     */
    public static HBox wrapPasswordWithToggle(PasswordField passwordField) {
        TextField plainField = new TextField();
        plainField.setPromptText(passwordField.getPromptText());
        plainField.getStyleClass().setAll(passwordField.getStyleClass());
        plainField.textProperty().bindBidirectional(passwordField.textProperty());
        plainField.setOnAction(passwordField.getOnAction());
        plainField.setVisible(false);
        plainField.setManaged(false);

        StackPane inputStack = new StackPane(passwordField, plainField);
        HBox.setHgrow(inputStack, Priority.ALWAYS);
        passwordField.setMaxWidth(Double.MAX_VALUE);
        plainField.setMaxWidth(Double.MAX_VALUE);

        Button toggle = new Button("Show");
        toggle.getStyleClass().add("password-toggle-btn");
        toggle.setFocusTraversable(false);
        toggle.setMinWidth(58);
        toggle.setOnAction(event -> {
            boolean showPlain = !plainField.isVisible();
            plainField.setVisible(showPlain);
            plainField.setManaged(showPlain);
            passwordField.setVisible(!showPlain);
            passwordField.setManaged(!showPlain);
            toggle.setText(showPlain ? "Hide" : "Show");
            if (showPlain) {
                plainField.requestFocus();
                plainField.positionCaret(plainField.getText().length());
            } else {
                passwordField.requestFocus();
                passwordField.positionCaret(passwordField.getText().length());
            }
        });

        HBox row = new HBox(8, inputStack, toggle);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    public static void alert(Alert.AlertType type, String title, String message) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> alert(type, title, message));
            return;
        }
        Alert alert = new Alert(type, message, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        styleDialog(alert.getDialogPane());
        alert.showAndWait();
    }

    public static void styleDialog(DialogPane pane) {
        String css = UiUtils.class.getResource("/com/auction/client/css/app.css").toExternalForm();
        if (!pane.getStylesheets().contains(css)) {
            pane.getStylesheets().add(css);
        }
        if (!pane.getStyleClass().contains("app-dialog")) {
            pane.getStyleClass().add("app-dialog");
        }
    }

    public static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("section-heading");
        return label;
    }

    public static Label muted(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        return label;
    }

    public static VBox emptyState(String title, String description) {
        VBox box = new VBox(8);
        box.getStyleClass().add("empty-state");
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("empty-title");
        Label descriptionLabel = new Label(description);
        descriptionLabel.getStyleClass().add("muted");
        descriptionLabel.setWrapText(true);
        box.getChildren().addAll(titleLabel, descriptionLabel);
        return box;
    }

    public static String rootMessage(Throwable error) {
        if (error == null) {
            return "Unexpected error.";
        }
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null || cause.getMessage().isBlank()
                ? cause.getClass().getSimpleName()
                : cause.getMessage();
    }
}
