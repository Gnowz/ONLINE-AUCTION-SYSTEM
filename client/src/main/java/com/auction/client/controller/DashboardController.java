package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionCardFactory;
import com.auction.client.component.AuctionData;
import com.auction.client.component.AuctionDetailDialog;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class DashboardController {
    @FXML private Label greetingLabel;
    @FXML private Label totalAuctions;
    @FXML private Label liveAuctions;
    @FXML private Label upcomingAuctions;
    @FXML private Label totalProducts;
    @FXML private VBox featuredHost;

    @FXML
    private void initialize() {
        String name = ClientContext.get().session().getUsername();
        greetingLabel.setText(greeting() + (name == null || name.isBlank() ? "" : ", " + name));
        loadData();
    }

    private void loadData() {
        var auctionsFuture = ClientContext.get().api().send("GET_AUCTIONS", new com.google.gson.JsonObject());
        var productsFuture = ClientContext.get().api().send("GET_PRODUCTS", new com.google.gson.JsonObject());
        AuctionData.load(auctionsFuture, productsFuture).whenComplete((entries, error) ->
                Platform.runLater(() -> {
                    if (error != null) {
                        featuredHost.getChildren().setAll(UiUtils.emptyState("Could not load marketplace data", message(error)));
                        totalAuctions.setText("—"); liveAuctions.setText("—");
                        upcomingAuctions.setText("—"); totalProducts.setText("—");
                        return;
                    }
                    Response auctionsResponse = auctionsFuture.join();
                    Response productsResponse = productsFuture.join();
                    JsonArray auctions = AuctionData.array(auctionsResponse.getData(), "auctions");
                    JsonArray products = AuctionData.array(productsResponse.getData(), "products");
                    int running = 0;
                    int upcoming = 0;
                    for (int i = 0; i < auctions.size(); i++) {
                        String status = AuctionData.value(auctions.get(i).getAsJsonObject(), "status");
                        if ("RUNNING".equals(status)) running++;
                        if ("OPEN".equals(status)) upcoming++;
                    }
                    totalAuctions.setText(String.valueOf(auctions.size()));
                    liveAuctions.setText(String.valueOf(running));
                    upcomingAuctions.setText(String.valueOf(upcoming));
                    totalProducts.setText(String.valueOf(products.size()));

                    List<AuctionData.Entry> live = byStatus(entries, "RUNNING");
                    List<AuctionData.Entry> next = byStatus(entries, "OPEN");
                    List<AuctionData.Entry> ended = byStatus(entries, "FINISHED");
                    Comparator<AuctionData.Entry> endSoonest = Comparator.comparing((AuctionData.Entry entry) -> instant(entry, "endTime"));
                    live.sort(endSoonest);
                    next.sort(Comparator.comparing(entry -> instant(entry, "startTime")));
                    ended.sort(endSoonest.reversed());
                    featuredHost.getChildren().setAll(
                            section("Live now", "Real-time bidding is open", live),
                            section("Coming up", "Scheduled auctions", next),
                            section("Recently closed", "Completed auction sessions", ended));
                }));
    }

    private VBox section(String title, String subtitle, List<AuctionData.Entry> entries) {
        VBox section = new VBox(9);
        HBox heading = new HBox(8);
        Label label = new Label(title); label.getStyleClass().add("section-heading");
        Label hint = new Label(subtitle); hint.getStyleClass().add("muted-small");
        heading.getChildren().addAll(label, hint);
        section.getChildren().add(heading);
        if (entries.isEmpty()) {
            section.getChildren().add(UiUtils.emptyState("No " + title.toLowerCase() + " auctions",
                    "There are no matching auction records returned by the server."));
        } else {
            HBox row = new HBox(14);
            for (int i = 0; i < Math.min(3, entries.size()); i++) {
                AuctionData.Entry entry = entries.get(i);
                row.getChildren().add(AuctionCardFactory.create(entry,
                        selected -> AuctionDetailDialog.show(selected, ignored -> loadData())));
            }
            section.getChildren().add(row);
        }
        return section;
    }

    private static List<AuctionData.Entry> byStatus(List<AuctionData.Entry> entries, String status) {
        List<AuctionData.Entry> result = new ArrayList<>();
        for (AuctionData.Entry entry : entries) {
            if (status.equals(AuctionData.value(entry.auction(), "status"))) result.add(entry);
        }
        return result;
    }

    @FXML private void openMarketplace() { ClientContext.get().navigation().show("marketplace"); }

    private static Instant instant(AuctionData.Entry entry, String field) {
        try { return Instant.parse(AuctionData.value(entry.auction(), field)); }
        catch (RuntimeException exception) { return Instant.MAX; }
    }
    private static String greeting() {
        int hour = java.time.LocalTime.now().getHour();
        if (hour < 12) return "Good morning";
        if (hour < 18) return "Good afternoon";
        return "Good evening";
    }
    private static String message(Throwable error) {
        Throwable cause = error; while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "Unexpected network error." : cause.getMessage();
    }
}
