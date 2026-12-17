package com.auction.client.component;
import com.auction.client.util.UiUtils;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import javafx.util.Duration;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.function.Consumer;

public final class AuctionCardFactory {
    private AuctionCardFactory() { }

    public static Node create(AuctionData.Entry entry, Consumer<AuctionData.Entry> onOpen) {
        String title = UiUtils.value(entry.product(), "name");
        String type = UiUtils.value(entry.product(), "type");

        String description = UiUtils.value(entry.product(), "description");
        String status = UiUtils.value(entry.auction(), "status");

        VBox card = new VBox(0);
        card.getStyleClass().add("auction-card");
        card.setMaxWidth(285);
        card.setPrefWidth(270);

        StackPane artwork = new StackPane();
        artwork.setMinHeight(170); artwork.setPrefHeight(170); artwork.setMaxHeight(170);
        artwork.getStyleClass().add("auction-card-artwork");
        String imageData = UiUtils.value(entry.product(), "imageData");
        if (!imageData.isBlank()) {
            try {
                ImageView photo = new ImageView(new Image(new ByteArrayInputStream(Base64.getDecoder().decode(imageData)), 520, 340, false, true));
                photo.setFitWidth(270); photo.setFitHeight(170); photo.setPreserveRatio(false);
                artwork.getChildren().add(photo);
            } catch (IllegalArgumentException ignored) { }
        }
        if (artwork.getChildren().isEmpty()) {
            Label artworkTitle = new Label(categoryGlyph(type)); artworkTitle.getStyleClass().add("auction-card-placeholder-glyph");
            artwork.getChildren().add(artworkTitle);
        }
        Label category = new Label(type.replace('_', ' ')); category.getStyleClass().add("auction-card-category");
        StackPane.setAlignment(category, Pos.TOP_LEFT); StackPane.setMargin(category, new Insets(12)); artwork.getChildren().add(category);

        VBox body = new VBox(9);
        body.getStyleClass().add("auction-card-body");
        HBox statusLine = new HBox();
        statusLine.setAlignment(Pos.CENTER_LEFT);
        Label statusLabel = new Label(statusLabel(status));
        statusLabel.getStyleClass().addAll("status-pill", statusClass(status));
        Region spacer = new Region();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        Label endLabel = new Label(countdown(entry));
        endLabel.getStyleClass().add("muted-small");
        statusLine.getChildren().addAll(statusLabel, spacer, endLabel);

        Label name = new Label(title.isBlank() ? "Untitled lot" : title);
        name.getStyleClass().add("auction-card-title");
        name.setWrapText(true);
        name.setMaxHeight(36);
        Label summary = new Label(description);
        summary.getStyleClass().add("auction-card-description");
        summary.setWrapText(true);
        summary.setMaxHeight(31);
        HBox priceLine = new HBox(6);
        priceLine.setAlignment(Pos.CENTER_LEFT);
        VBox priceBox = new VBox(3);
        Label priceCaption = new Label("CURRENT BID");
        priceCaption.getStyleClass().add("metric-label");
        Label price = new Label(UiUtils.money(UiUtils.value(entry.auction(), "currentPrice")));
        price.getStyleClass().add("auction-card-price");
        priceBox.getChildren().addAll(priceCaption, price);
        priceLine.getChildren().add(priceBox);
        body.getChildren().addAll(statusLine, name, summary, priceLine);

        HBox footer = new HBox();
        footer.getStyleClass().add("auction-card-footer");
        footer.setAlignment(Pos.CENTER_RIGHT);
        Button view = new Button("View lot   →");
        view.getStyleClass().add("button-ghost");
        view.setOnAction(event -> onOpen.accept(entry));
        footer.getChildren().add(view);
        card.getChildren().addAll(artwork, body, footer);

        Timeline timer = new Timeline(new KeyFrame(Duration.seconds(1), event -> endLabel.setText(countdown(entry))));
        timer.setCycleCount(Timeline.INDEFINITE);
        card.sceneProperty().addListener((observable, oldScene, newScene) -> {
            if (newScene == null) timer.stop(); else timer.play();
        });
        return card;
    }

    private static String categoryGlyph(String type) {
        return switch (type.toUpperCase(Locale.ROOT)) {
            case "ART" -> "✧";
            case "VEHICLE" -> "◈";
            case "ELECTRONICS" -> "⌘";
            default -> "◇";
        };
    }

    public static String statusLabel(String status) {
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "RUNNING" -> "LIVE AUCTION";
            case "OPEN" -> "UPCOMING";
            case "FINISHED" -> "CLOSED";
            default -> status.isBlank() ? "UNKNOWN" : status;
        };
    }

    private static String statusClass(String status) {
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "RUNNING" -> "status-running";
            case "OPEN" -> "status-open";
            case "FINISHED" -> "status-finished";
            default -> "status-other";
        };
    }

    private static String countdown(AuctionData.Entry entry) {
        String status = UiUtils.value(entry.auction(), "status");
        String target = "RUNNING".equals(status)
                ? UiUtils.value(entry.auction(), "endTime")
                : UiUtils.value(entry.auction(), "startTime");
        try {
            Instant instant = Instant.parse(target);
            long seconds = Math.max(0, ChronoUnit.SECONDS.between(Instant.now(), instant));
            long days = seconds / 86400;
            long hours = (seconds % 86400) / 3600;
            long minutes = (seconds % 3600) / 60;
            if ("FINISHED".equals(status)) return "Ended";
            return days > 0 ? days + "d " + hours + "h left" : String.format("%02dh %02dm", hours, minutes);
        } catch (RuntimeException exception) {
            return "Schedule unavailable";
        }
    }
}
