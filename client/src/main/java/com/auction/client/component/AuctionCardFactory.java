package com.auction.client.component;

import com.auction.client.util.CountdownPulse;
import com.auction.client.util.ImageCache;
import com.auction.client.util.UiUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.Locale;
import java.util.function.Consumer;

public final class AuctionCardFactory {
    private AuctionCardFactory() {
    }

    public static Node create(AuctionData.Entry entry, Consumer<AuctionData.Entry> onOpen) {
        String title = UiUtils.value(entry.product(), "name");
        String type = UiUtils.value(entry.product(), "type");
        String description = UiUtils.value(entry.product(), "description");
        String status = UiUtils.value(entry.auction(), "status");
        String startTime = UiUtils.value(entry.auction(), "startTime");
        String endTime = UiUtils.value(entry.auction(), "endTime");
        boolean isLeading = UiUtils.bool(entry.auction(), "isLeading");
        int extensionCount = UiUtils.integer(entry.auction(), "extensionCount", 0);
        int bidCount = UiUtils.integer(entry.auction(), "bidCount", 0);
        String leaderLabel = UiUtils.value(entry.auction(), "leadingBidderLabel");
        String shopName = UiUtils.value(entry.auction(), "shopName");

        VBox card = new VBox(0);
        card.getStyleClass().add("auction-card");
        card.setMaxWidth(295);
        card.setPrefWidth(278);

        StackPane artwork = new StackPane();
        artwork.setMinHeight(168);
        artwork.setPrefHeight(168);
        artwork.setMaxHeight(168);
        artwork.getStyleClass().add("auction-card-artwork");

        String imageData = UiUtils.value(entry.product(), "imageData");
        Image cachedImage = ImageCache.decode(imageData, 540, 336, false);
        if (cachedImage != null) {
            ImageView photo = new ImageView(cachedImage);
            photo.setFitWidth(278);
            photo.setFitHeight(168);
            photo.setPreserveRatio(false);
            artwork.getChildren().add(photo);
        } else {
            Label glyph = new Label(categoryGlyph(type));
            glyph.getStyleClass().add("auction-card-placeholder-glyph");
            artwork.getChildren().add(glyph);
        }

        Label category = new Label(type.replace('_', ' '));
        category.getStyleClass().add("auction-card-category");
        StackPane.setAlignment(category, Pos.TOP_LEFT);
        StackPane.setMargin(category, new Insets(11));
        artwork.getChildren().add(category);

        if (isLeading) {
            Label leadBadge = new Label("YOU LEAD");
            leadBadge.getStyleClass().add("badge-leading");
            StackPane.setAlignment(leadBadge, Pos.TOP_RIGHT);
            StackPane.setMargin(leadBadge, new Insets(11));
            artwork.getChildren().add(leadBadge);
        } else if (extensionCount > 0 && "RUNNING".equalsIgnoreCase(status)) {
            Label extBadge = new Label("EXTENDED +" + extensionCount);
            extBadge.getStyleClass().add("badge-extended");
            StackPane.setAlignment(extBadge, Pos.TOP_RIGHT);
            StackPane.setMargin(extBadge, new Insets(11));
            artwork.getChildren().add(extBadge);
        }

        VBox body = new VBox(8);
        body.getStyleClass().add("auction-card-body");

        HBox statusLine = new HBox(6);
        statusLine.setAlignment(Pos.CENTER_LEFT);
        Label statusLabel = new Label(statusLabel(status));
        statusLabel.getStyleClass().addAll("status-pill", statusClass(status));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label countdownLabel = new Label();
        countdownLabel.getStyleClass().add("muted-small");
        statusLine.getChildren().addAll(statusLabel, spacer, countdownLabel);

        Label name = new Label(title.isBlank() ? "Untitled lot" : title);
        name.getStyleClass().add("auction-card-title");
        name.setWrapText(true);
        name.setMinHeight(38);
        name.setMaxHeight(38);

        String subtitleText = !shopName.isBlank() ? shopName + " · " + description : description;
        Label summary = new Label(subtitleText);
        summary.getStyleClass().add("auction-card-description");
        summary.setWrapText(true);
        summary.setMinHeight(32);
        summary.setMaxHeight(32);

        HBox priceRow = new HBox(10);
        priceRow.setAlignment(Pos.CENTER_LEFT);
        VBox priceBox = new VBox(2);
        Label priceCaption = new Label("RUNNING".equalsIgnoreCase(status) || bidCount > 0 ? "CURRENT BID" : "STARTING PRICE");
        priceCaption.getStyleClass().add("metric-label");
        Label priceValue = new Label(UiUtils.money(UiUtils.value(entry.auction(), "currentPrice")));
        priceValue.getStyleClass().add("auction-card-price");
        priceBox.getChildren().addAll(priceCaption, priceValue);

        Region priceSpacer = new Region();
        HBox.setHgrow(priceSpacer, Priority.ALWAYS);

        VBox metaBox = new VBox(2);
        metaBox.setAlignment(Pos.CENTER_RIGHT);
        Label bidsLabel = new Label(bidCount + (bidCount == 1 ? " bid" : " bids"));
        bidsLabel.getStyleClass().add("muted-small");
        Label leaderInfo = new Label(leaderLabel.isBlank() ? "No bids yet" : "Lead: " + leaderLabel);
        leaderInfo.getStyleClass().add("muted-small");
        metaBox.getChildren().addAll(bidsLabel, leaderInfo);

        priceRow.getChildren().addAll(priceBox, priceSpacer, metaBox);
        body.getChildren().addAll(statusLine, name, summary, priceRow);

        HBox footer = new HBox(8);
        footer.getStyleClass().add("auction-card-footer");
        footer.setAlignment(Pos.CENTER_LEFT);
        Label scheduleHint = new Label("Ends " + UiUtils.date(endTime));
        scheduleHint.getStyleClass().add("muted-small");
        Region footerSpacer = new Region();
        HBox.setHgrow(footerSpacer, Priority.ALWAYS);
        Button view = new Button("RUNNING".equalsIgnoreCase(status) ? "Inspect & Bid →" : "View Lot →");
        view.getStyleClass().add("button-ghost");
        view.setOnAction(event -> onOpen.accept(entry));
        footer.getChildren().addAll(scheduleHint, footerSpacer, view);

        card.setOnMouseClicked(event -> {
            if (!(event.getTarget() instanceof Button)) {
                onOpen.accept(entry);
            }
        });
        card.getChildren().addAll(artwork, body, footer);

        CountdownPulse.bindToNode(card, () -> {
            countdownLabel.setText(UiUtils.formatCountdown(status, startTime, endTime));
            boolean urgent = UiUtils.isClosingSoon(status, endTime, 60);
            if (urgent && !countdownLabel.getStyleClass().contains("countdown-urgent")) {
                countdownLabel.getStyleClass().add("countdown-urgent");
            } else if (!urgent) {
                countdownLabel.getStyleClass().remove("countdown-urgent");
            }
        });
        return card;
    }

    public static String categoryGlyph(String type) {
        return switch (type == null ? "" : type.toUpperCase(Locale.ROOT)) {
            case "ART" -> "✧";
            case "VEHICLE" -> "◈";
            case "ELECTRONICS" -> "⌘";
            default -> "◇";
        };
    }

    public static String statusLabel(String status) {
        return switch (status == null ? "" : status.toUpperCase(Locale.ROOT)) {
            case "RUNNING" -> "LIVE AUCTION";
            case "OPEN" -> "UPCOMING";
            case "FINISHED" -> "COMPLETED";
            case "PAID" -> "SETTLED";
            case "CANCELED" -> "CANCELED";
            default -> (status == null || status.isBlank()) ? "UNKNOWN" : status;
        };
    }

    public static String statusClass(String status) {
        return switch (status == null ? "" : status.toUpperCase(Locale.ROOT)) {
            case "RUNNING" -> "status-running";
            case "OPEN" -> "status-open";
            case "FINISHED", "PAID" -> "status-finished";
            case "CANCELED" -> "status-canceled";
            default -> "status-other";
        };
    }
}
