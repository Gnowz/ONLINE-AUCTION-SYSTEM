package com.auction.client.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class UiUtils {
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.##");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm")
            .withLocale(Locale.ENGLISH).withZone(ZoneId.systemDefault());

    private UiUtils() { }

    public static String value(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) return "";
        JsonElement element = object.get(key);
        return element.isJsonPrimitive() ? element.getAsString() : element.toString();
    }

    public static BigDecimal decimal(JsonObject object, String key) {
        try { return new BigDecimal(value(object, key)); }
        catch (RuntimeException exception) { return BigDecimal.ZERO; }
    }

    public static String money(String value) {
        try { return MONEY.format(new BigDecimal(value)) + " VND"; }
        catch (RuntimeException exception) { return "—"; }
    }

    public static String money(BigDecimal value) { return MONEY.format(value) + " VND"; }

    public static String date(String value) {
        try { return DATE.format(Instant.parse(value)); }
        catch (RuntimeException exception) { return "—"; }
    }

    public static void alert(Alert.AlertType type, String title, String message) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> alert(type, title, message));
            return;
        }
        Alert alert = new Alert(type, message, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        DialogPane pane = alert.getDialogPane();
        pane.getStylesheets().add(UiUtils.class.getResource(
                "/com/auction/client/css/app.css").toExternalForm());
        pane.getStyleClass().add("app-dialog");
        alert.showAndWait();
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
}
