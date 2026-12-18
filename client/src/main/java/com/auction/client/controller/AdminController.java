package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionCardFactory;
import com.auction.client.component.AuctionData;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class AdminController implements RefreshableView {
    @FXML private Label userCount;
    @FXML private Label auctionCount;
    @FXML private Label productCount;
    @FXML private Label healthSummaryLabel;
    @FXML private TextField userSearchField;
    @FXML private TextField productSearchField;
    @FXML private TextField auctionSearchField;
    @FXML private VBox userList;
    @FXML private VBox productList;
    @FXML private VBox auctionList;
    @FXML private VBox systemDiagnosticsBox;

    private List<JsonObject> users = new ArrayList<>();
    private List<JsonObject> products = new ArrayList<>();
    private List<JsonObject> auctions = new ArrayList<>();
    private Set<String> auctionItemIds = new HashSet<>();
    private Set<String> protectedSellerIds = new HashSet<>();
    private Map<String, String> productNames = new HashMap<>();

    @FXML
    private void initialize() {
        if (!"ADMIN".equals(ClientContext.get().session().getRole())) {
            userList.getChildren().setAll(UiUtils.emptyState("Access Restricted",
                    "Administrator role is required to view system governance controls."));
            return;
        }
        userSearchField.textProperty().addListener((o, a, b) -> renderUsers());
        productSearchField.textProperty().addListener((o, a, b) -> renderProducts());
        auctionSearchField.textProperty().addListener((o, a, b) -> renderAuctions());
        refresh();
    }

    @Override
    public void onRealtimeEvent(Response event) {
        if ("ADMIN".equals(ClientContext.get().session().getRole())) {
            refresh();
        }
    }

    @FXML
    private void refresh() {
        var usersFuture = ClientContext.get().api().send("GET_USERS", new JsonObject());
        var productsFuture = ClientContext.get().api().send("GET_PRODUCTS", new JsonObject());
        var auctionsFuture = ClientContext.get().api().send("GET_AUCTIONS", new JsonObject());
        var systemFuture = ClientContext.get().api().send("GET_SYSTEM_STATUS", new JsonObject());

        usersFuture.thenCombine(productsFuture, AdminData::new)
                .thenCombine(auctionsFuture, (partial, auctionRes) ->
                        new AdminData(partial.users(), partial.products(), auctionRes))
                .whenComplete((data, error) -> Platform.runLater(() -> {
                    if (error != null) {
                        showLoadError(error);
                        return;
                    }
                    if (!data.users().isSuccess() || !data.products().isSuccess() || !data.auctions().isSuccess()) {
                        String message = !data.users().isSuccess() ? data.users().getMessage()
                                : !data.products().isSuccess() ? data.products().getMessage()
                                : data.auctions().getMessage();
                        showLoadError(new IllegalStateException(message));
                        return;
                    }
                    users = objects(AuctionData.array(data.users().getData(), "users"));
                    products = objects(AuctionData.array(data.products().getData(), "products"));
                    auctions = objects(AuctionData.array(data.auctions().getData(), "auctions"));
                    auctionItemIds = new HashSet<>();
                    protectedSellerIds = new HashSet<>();
                    for (JsonObject auction : auctions) {
                        auctionItemIds.add(AuctionData.value(auction, "itemId"));
                        protectedSellerIds.add(AuctionData.value(auction, "sellerId"));
                    }
                    productNames = new HashMap<>();
                    for (JsonObject product : products) {
                        productNames.put(AuctionData.value(product, "itemId"), AuctionData.value(product, "name"));
                        protectedSellerIds.add(AuctionData.value(product, "sellerId"));
                    }
                    userCount.setText(String.valueOf(users.size()));
                    auctionCount.setText(String.valueOf(auctions.size()));
                    productCount.setText(String.valueOf(products.size()));
                    renderUsers();
                    renderProducts();
                    renderAuctions();
                }));

        systemFuture.whenComplete((res, err) -> Platform.runLater(() -> {
            if (err != null || res == null || !res.isSuccess()) {
                healthSummaryLabel.setText("—");
                return;
            }
            JsonObject sys = res.getData();
            boolean healthy = UiUtils.bool(sys, "integrityHealthy");
            int clients = UiUtils.integer(sys, "connectedClients", 0);
            healthSummaryLabel.setText(healthy ? "OK · " + clients + " TCP" : "CHECK");
            renderSystemDiagnostics(sys);
        }));
    }

    private void renderUsers() {
        String q = queryOf(userSearchField);
        List<Node> rows = new ArrayList<>();
        String currentUserId = ClientContext.get().session().getUserId();

        for (JsonObject user : users) {
            String id = AuctionData.value(user, "userId");
            String username = AuctionData.value(user, "username");
            String role = AuctionData.value(user, "role");
            String email = AuctionData.value(user, "email");
            String shop = AuctionData.value(user, "shopName");
            if (!q.isBlank() && !(username + " " + email + " " + role + " " + shop).toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }

            VBox details = new VBox(3);
            HBox titleRow = new HBox(8);
            titleRow.setAlignment(Pos.CENTER_LEFT);
            Label name = new Label(username);
            name.getStyleClass().add("inventory-name");
            Label rolePill = new Label(role);
            rolePill.getStyleClass().addAll("status-pill", "status-other");
            titleRow.getChildren().addAll(name, rolePill);

            Label meta = new Label(email
                    + (shop.isBlank() ? "" : "  ·  Shop: " + shop)
                    + "  ·  Created " + UiUtils.date(AuctionData.value(user, "createdAt")));
            meta.getStyleClass().add("inventory-meta");
            details.getChildren().addAll(titleRow, meta);

            HBox row = new HBox(12, details, spacer());
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");

            if ("ADMIN".equals(role) || id.equals(currentUserId)) {
                Label protectedLabel = new Label("PROTECTED ADMIN");
                protectedLabel.getStyleClass().add("available-label");
                row.getChildren().add(protectedLabel);
            } else if ("SELLER".equals(role) && protectedSellerIds.contains(id)) {
                Label protectedLabel = new Label("HAS CATALOG / AUCTION RECORDS");
                protectedLabel.getStyleClass().add("unavailable-label");
                row.getChildren().add(protectedLabel);
            } else {
                Button delete = new Button("Delete Account");
                delete.getStyleClass().add("button-danger");
                delete.setOnAction(event -> confirmDeleteUser(id, username));
                row.getChildren().add(delete);
            }
            rows.add(row);
        }
        userList.getChildren().setAll(rows.isEmpty()
                ? List.of(UiUtils.emptyState("No matching users", "No user accounts matched your filter."))
                : rows);
    }

    private void renderProducts() {
        String q = queryOf(productSearchField);
        List<Node> rows = new ArrayList<>();
        for (JsonObject product : products) {
            String id = AuctionData.value(product, "itemId");
            String nameValue = AuctionData.value(product, "name");
            String type = AuctionData.value(product, "type");
            String sellerName = AuctionData.value(product, "sellerName");
            if (!q.isBlank() && !(nameValue + " " + type + " " + sellerName).toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }

            VBox details = new VBox(3);
            Label name = new Label(nameValue);
            name.getStyleClass().add("inventory-name");
            Label meta = new Label(type + "  ·  Start " + UiUtils.money(AuctionData.value(product, "startingPrice"))
                    + "  ·  Seller: " + (sellerName.isBlank() ? shortId(AuctionData.value(product, "sellerId")) : "@" + sellerName));
            meta.getStyleClass().add("inventory-meta");
            details.getChildren().addAll(name, meta);

            HBox row = new HBox(12, details, spacer());
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");

            if (auctionItemIds.contains(id)) {
                Label linked = new Label("LINKED TO AUCTION · PROTECTED");
                linked.getStyleClass().add("unavailable-label");
                row.getChildren().add(linked);
            } else {
                Button delete = new Button("Remove Product");
                delete.getStyleClass().add("button-danger");
                delete.setOnAction(event -> confirmDeleteProduct(id, nameValue));
                row.getChildren().add(delete);
            }
            rows.add(row);
        }
        productList.getChildren().setAll(rows.isEmpty()
                ? List.of(UiUtils.emptyState("No matching products", "No catalog items matched your filter."))
                : rows);
    }

    private void renderAuctions() {
        String q = queryOf(auctionSearchField);
        List<Node> rows = new ArrayList<>();
        for (JsonObject auction : auctions) {
            String id = AuctionData.value(auction, "auctionId");
            String status = AuctionData.value(auction, "status");
            String itemId = AuctionData.value(auction, "itemId");
            String productName = productNames.getOrDefault(itemId, "Product " + shortId(itemId));
            if (!q.isBlank() && !(productName + " " + status).toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }

            VBox details = new VBox(3);
            HBox topLine = new HBox(8);
            topLine.setAlignment(Pos.CENTER_LEFT);
            Label name = new Label(productName);
            name.getStyleClass().add("inventory-name");
            Label pill = new Label(AuctionCardFactory.statusLabel(status));
            pill.getStyleClass().addAll("status-pill", AuctionCardFactory.statusClass(status));
            topLine.getChildren().addAll(name, pill);

            Label meta = new Label("Current: " + UiUtils.money(AuctionData.value(auction, "currentPrice"))
                    + "  ·  Bids: " + UiUtils.integer(auction, "bidCount", 0)
                    + "  ·  Extensions: " + UiUtils.integer(auction, "extensionCount", 0)
                    + "  ·  " + UiUtils.date(AuctionData.value(auction, "startTime"))
                    + " → " + UiUtils.date(AuctionData.value(auction, "endTime")));
            meta.getStyleClass().add("inventory-meta");
            details.getChildren().addAll(topLine, meta);

            HBox row = new HBox(12, details, spacer());
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");

            if ("OPEN".equals(status)) {
                Button cancel = new Button("Cancel Upcoming");
                cancel.getStyleClass().add("button-danger");
                cancel.setOnAction(event -> confirmCancelAuction(id, productName));
                row.getChildren().add(cancel);
            } else {
                Label readOnly = new Label("AUDIT PROTECTED");
                readOnly.getStyleClass().add("available-label");
                row.getChildren().add(readOnly);
            }
            rows.add(row);
        }
        auctionList.getChildren().setAll(rows.isEmpty()
                ? List.of(UiUtils.emptyState("No matching auctions", "No auction sessions matched your filter."))
                : rows);
    }

    private void renderSystemDiagnostics(JsonObject sys) {
        List<Node> rows = new ArrayList<>();
        rows.add(diagRow("Java Runtime", "JDK " + UiUtils.value(sys, "javaVersion")));
        rows.add(diagRow("Server Authoritative Clock (UTC)", UiUtils.value(sys, "serverTimeUtc")));
        rows.add(diagRow("Connected TCP Clients", String.valueOf(UiUtils.integer(sys, "connectedClients", 0))));
        rows.add(diagRow("Authenticated Sessions", String.valueOf(UiUtils.integer(sys, "authenticatedSessions", 0))));
        rows.add(diagRow("Lifecycle Scheduler Active", UiUtils.bool(sys, "schedulerRunning") ? "RUNNING" : "IDLE"));
        rows.add(diagRow("Anti-Sniping Policy",
                "Final " + UiUtils.integer(sys, "antiSnipingWindowSeconds", 30)
                        + "s window → +" + UiUtils.integer(sys, "antiSnipingExtensionSeconds", 120) + "s extension"));
        boolean healthy = UiUtils.bool(sys, "integrityHealthy");
        rows.add(diagRow("Persistence DataIntegrityChecker",
                healthy ? "PASS (0 inconsistencies across auctions, bids, and proxy configs)"
                        : "ISSUES DETECTED: " + AuctionData.array(sys, "integrityIssues")));
        systemDiagnosticsBox.getChildren().setAll(rows);
    }

    private static HBox diagRow(String key, String val) {
        Label k = new Label(key);
        k.getStyleClass().add("field-label");
        Label v = new Label(val);
        v.getStyleClass().add("mono-text");
        HBox row = new HBox(12, k, spacer(), v);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("inventory-row");
        return row;
    }

    private void confirmDeleteUser(String id, String username) {
        confirm("Delete User Account",
                "Permanently delete user '" + username + "'? Accounts with auction or bid history remain protected.",
                () -> send("DELETE_USER", "userId", id));
    }

    private void confirmDeleteProduct(String id, String name) {
        confirm("Remove Unlisted Product",
                "Remove product '" + name + "'? Products linked to auctions are protected.",
                () -> send("ADMIN_DELETE_PRODUCT", "itemId", id));
    }

    private void confirmCancelAuction(String id, String name) {
        confirm("Cancel Upcoming Auction",
                "Cancel upcoming auction for '" + name + "' before bidding begins?",
                () -> send("ADMIN_CANCEL_AUCTION", "auctionId", id));
    }

    private void confirm(String title, String message, Runnable action) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.CANCEL, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        UiUtils.styleDialog(alert.getDialogPane());
        alert.showAndWait().ifPresent(button -> {
            if (button == ButtonType.OK) action.run();
        });
    }

    private void send(String command, String field, String value) {
        JsonObject data = new JsonObject();
        data.addProperty(field, value);
        ClientContext.get().api().send(command, data).whenComplete((response, error) -> Platform.runLater(() -> {
            if (error != null) {
                UiUtils.alert(Alert.AlertType.ERROR, "Request failed", UiUtils.rootMessage(error));
            } else if (!response.isSuccess()) {
                UiUtils.alert(Alert.AlertType.WARNING, "Action not completed", response.getMessage());
            } else {
                refresh();
            }
        }));
    }

    private void showLoadError(Throwable error) {
        String detail = UiUtils.rootMessage(error);
        userList.getChildren().setAll(UiUtils.emptyState("User governance unavailable", detail));
        productList.getChildren().setAll(UiUtils.emptyState("Product moderation unavailable", detail));
        auctionList.getChildren().setAll(UiUtils.emptyState("Auction governance unavailable", detail));
        userCount.setText("—");
        auctionCount.setText("—");
        productCount.setText("—");
        healthSummaryLabel.setText("—");
    }

    private static String queryOf(TextField field) {
        return field == null || field.getText() == null ? "" : field.getText().trim().toLowerCase(Locale.ROOT);
    }

    private static List<JsonObject> objects(JsonArray array) {
        List<JsonObject> result = new ArrayList<>();
        for (int index = 0; index < array.size(); index++) {
            if (array.get(index).isJsonObject()) result.add(array.get(index).getAsJsonObject());
        }
        return result;
    }

    private static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }

    private static String shortId(String id) {
        if (id == null || id.isBlank()) return "—";
        return id.length() > 10 ? id.substring(0, 10) + "…" : id;
    }

    private record AdminData(Response users, Response products, Response auctions) {
        private AdminData(Response users, Response products) {
            this(users, products, null);
        }
    }
}
