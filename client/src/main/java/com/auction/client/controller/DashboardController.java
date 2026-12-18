package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionCardFactory;
import com.auction.client.component.AuctionData;
import com.auction.client.component.AuctionDetailDialog;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class DashboardController implements RefreshableView {
    @FXML private Label greetingLabel;
    @FXML private Label liveAuctions;
    @FXML private Label upcomingAuctions;
    @FXML private Label completedAuctions;
    @FXML private Label userMetricLabel;
    @FXML private Label userMetricValue;
    @FXML private Label userMetricFootnote;
    @FXML private Button secondaryQuickButton;
    @FXML private VBox activityFeedBox;
    @FXML private VBox featuredHost;

    @FXML
    private void initialize() {
        String name = ClientContext.get().session().getUsername();
        String role = ClientContext.get().session().getRole();
        greetingLabel.setText(greeting() + (name == null || name.isBlank() ? "" : ", " + name));

        if ("SELLER".equals(role)) {
            secondaryQuickButton.setText("Open Seller Studio →");
            userMetricLabel.setText("MY CATALOG ITEMS");
            userMetricFootnote.setText("Products owned by your shop");
        } else if ("ADMIN".equals(role)) {
            secondaryQuickButton.setText("Open Administration →");
            userMetricLabel.setText("TOTAL CATALOG");
            userMetricFootnote.setText("Registered products on server");
        } else {
            secondaryQuickButton.setText("My Proxy Bids & Account →");
            userMetricLabel.setText("LEADING / AUTO-BIDS");
            userMetricFootnote.setText("Active lots you lead or proxy");
        }
        loadData();
    }

    @Override
    public void onRealtimeEvent(Response event) {
        loadData();
    }

    @FXML
    private void refreshDashboard() {
        loadData();
    }

    private void loadData() {
        var auctionsFuture = ClientContext.get().api().send("GET_AUCTIONS", new JsonObject());
        var productsFuture = ClientContext.get().api().send("GET_PRODUCTS", new JsonObject());
        var activityFuture = ClientContext.get().api().send("GET_MY_ACTIVITY", new JsonObject());

        AuctionData.load(auctionsFuture, productsFuture).whenComplete((entries, error) ->
                Platform.runLater(() -> {
                    if (error != null) {
                        featuredHost.getChildren().setAll(
                                UiUtils.emptyState("Could not load marketplace data", UiUtils.rootMessage(error)));
                        liveAuctions.setText("—");
                        upcomingAuctions.setText("—");
                        completedAuctions.setText("—");
                        userMetricValue.setText("—");
                        return;
                    }
                    Response auctionsResponse = auctionsFuture.join();
                    Response productsResponse = productsFuture.join();
                    JsonArray auctions = AuctionData.array(auctionsResponse.getData(), "auctions");
                    JsonArray products = AuctionData.array(productsResponse.getData(), "products");

                    int running = 0;
                    int upcoming = 0;
                    int completed = 0;
                    for (int i = 0; i < auctions.size(); i++) {
                        String status = AuctionData.value(auctions.get(i).getAsJsonObject(), "status");
                        if ("RUNNING".equals(status)) running++;
                        else if ("OPEN".equals(status)) upcoming++;
                        else if ("FINISHED".equals(status) || "PAID".equals(status)) completed++;
                    }
                    liveAuctions.setText(String.valueOf(running));
                    upcomingAuctions.setText(String.valueOf(upcoming));
                    completedAuctions.setText(String.valueOf(completed));

                    String role = ClientContext.get().session().getRole();
                    String myId = ClientContext.get().session().getUserId();
                    if ("SELLER".equals(role)) {
                        int myProducts = 0;
                        for (int i = 0; i < products.size(); i++) {
                            if (myId.equals(AuctionData.value(products.get(i).getAsJsonObject(), "sellerId"))) {
                                myProducts++;
                            }
                        }
                        userMetricValue.setText(String.valueOf(myProducts));
                    } else if ("ADMIN".equals(role)) {
                        userMetricValue.setText(String.valueOf(products.size()));
                    }

                    List<AuctionData.Entry> live = byStatus(entries, "RUNNING");
                    List<AuctionData.Entry> next = byStatus(entries, "OPEN");
                    List<AuctionData.Entry> ended = byStatus(entries, "FINISHED");
                    Comparator<AuctionData.Entry> endSoonest =
                            Comparator.comparing((AuctionData.Entry entry) -> instant(entry, "endTime"));
                    live.sort(endSoonest);
                    next.sort(Comparator.comparing(entry -> instant(entry, "startTime")));
                    ended.sort(endSoonest.reversed());

                    featuredHost.getChildren().setAll(
                            section("Live Auctions", "Competitive manual & automatic proxy bidding open now", live),
                            section("Upcoming Lots", "Scheduled sessions starting soon", next),
                            section("Completed Auctions", "Recently concluded auction results", ended)
                    );
                }));

        activityFuture.whenComplete((res, err) -> Platform.runLater(() -> {
            if (err != null || res == null || !res.isSuccess()) {
                activityFeedBox.getChildren().setAll(new Label("No personal bidding activity recorded yet."));
                return;
            }
            JsonObject act = res.getData();
            if ("BIDDER".equals(ClientContext.get().session().getRole())) {
                int leading = UiUtils.integer(act, "leadingCount", 0);
                int autoBids = UiUtils.integer(act, "activeAutoBidCount", 0);
                userMetricValue.setText(leading + " / " + autoBids);
            }
            renderRecentActivity(AuctionData.array(act, "recentBids"));
        }));
    }

    private void renderRecentActivity(JsonArray recentBids) {
        if (recentBids.isEmpty()) {
            Label empty = new Label("No recent bidding events for your account yet. Explore Live Auctions to place your first bid.");
            empty.getStyleClass().add("muted");
            empty.setWrapText(true);
            activityFeedBox.getChildren().setAll(empty);
            return;
        }
        List<HBox> rows = new ArrayList<>();
        for (int i = 0; i < Math.min(5, recentBids.size()); i++) {
            JsonObject bid = recentBids.get(i).getAsJsonObject();
            Label product = new Label(UiUtils.value(bid, "productName"));
            product.getStyleClass().add("inventory-name");
            Label typePill = new Label("AUTO".equals(UiUtils.value(bid, "bidType")) ? "AUTO-PROXY" : "MANUAL");
            typePill.getStyleClass().add("AUTO".equals(UiUtils.value(bid, "bidType")) ? "badge-autobid" : "status-other");
            Label leadPill = new Label(UiUtils.bool(bid, "isLeading") ? "LEADING" : "OUTBID");
            leadPill.getStyleClass().add(UiUtils.bool(bid, "isLeading") ? "badge-leading" : "status-other");

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Label amount = new Label(UiUtils.money(UiUtils.value(bid, "amount")));
            amount.setStyle("-fx-font-weight: 800;");
            Label time = new Label(UiUtils.date(UiUtils.value(bid, "placedAt")));
            time.getStyleClass().add("muted-small");

            HBox row = new HBox(10, product, typePill, leadPill, spacer, amount, time);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("bid-history-row");
            rows.add(row);
        }
        activityFeedBox.getChildren().setAll(rows);
    }

    private VBox section(String title, String subtitle, List<AuctionData.Entry> entries) {
        VBox section = new VBox(10);
        HBox heading = new HBox(10);
        heading.setAlignment(Pos.CENTER_LEFT);
        Label label = new Label(title + " (" + entries.size() + ")");
        label.getStyleClass().add("section-heading");
        Label hint = new Label(subtitle);
        hint.getStyleClass().add("muted-small");
        heading.getChildren().addAll(label, hint);
        section.getChildren().add(heading);

        if (entries.isEmpty()) {
            section.getChildren().add(UiUtils.emptyState("No " + title.toLowerCase(),
                    "No matching auction sessions returned by the authoritative server."));
        } else {
            FlowPane cards = new FlowPane(14, 14);
            for (int i = 0; i < Math.min(4, entries.size()); i++) {
                AuctionData.Entry entry = entries.get(i);
                cards.getChildren().add(AuctionCardFactory.create(entry,
                        selected -> AuctionDetailDialog.show(selected, ignored -> loadData())));
            }
            section.getChildren().add(cards);
        }
        return section;
    }

    private static List<AuctionData.Entry> byStatus(List<AuctionData.Entry> entries, String status) {
        List<AuctionData.Entry> result = new ArrayList<>();
        for (AuctionData.Entry entry : entries) {
            if (status.equals(AuctionData.value(entry.auction(), "status"))) {
                result.add(entry);
            }
        }
        return result;
    }

    @FXML
    private void openMarketplace() {
        ClientContext.get().navigation().show("marketplace");
    }

    @FXML
    private void handleSecondaryQuickAction() {
        String role = ClientContext.get().session().getRole();
        if ("SELLER".equals(role)) {
            ClientContext.get().navigation().show("seller");
        } else if ("ADMIN".equals(role)) {
            ClientContext.get().navigation().show("admin");
        } else {
            ClientContext.get().navigation().show("account");
        }
    }

    private static Instant instant(AuctionData.Entry entry, String field) {
        try {
            return Instant.parse(AuctionData.value(entry.auction(), field));
        } catch (RuntimeException exception) {
            return Instant.MAX;
        }
    }

    private static String greeting() {
        int hour = LocalTime.now(UiUtils.activeZone()).getHour();
        if (hour < 12) return "Good morning";
        if (hour < 18) return "Good afternoon";
        return "Good evening";
    }
}
