package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionData;
import com.auction.client.util.UiUtils;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AdminController {
    @FXML private Label userCount;
    @FXML private Label auctionCount;
    @FXML private Label productCount;
    @FXML private VBox userList;
    @FXML private VBox productList;
    @FXML private VBox auctionList;

    private List<JsonObject> users = new ArrayList<>();
    private List<JsonObject> products = new ArrayList<>();
    private List<JsonObject> auctions = new ArrayList<>();
    private Set<String> auctionItemIds = new HashSet<>();
    private Set<String> protectedSellerIds = new HashSet<>();
    private Map<String, String> productNames = new HashMap<>();

    @FXML
    private void initialize() {
        refresh();
    }

    @FXML
    private void refresh() {
        userList.getChildren().setAll(new Label("Loading user records…"));
        productList.getChildren().setAll(new Label("Loading product records…"));
        auctionList.getChildren().setAll(new Label("Loading auction records…"));

        var usersFuture = ClientContext.get().api().send("GET_USERS", new JsonObject());
        var productsFuture = ClientContext.get().api().send("GET_PRODUCTS", new JsonObject());
        var auctionsFuture = ClientContext.get().api().send("GET_AUCTIONS", new JsonObject());
        usersFuture.thenCombine(productsFuture, AdminData::new)
                .thenCombine(auctionsFuture, (partial, auctionResponse) ->
                        new AdminData(partial.users(), partial.products(), auctionResponse))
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
    }

    private void renderUsers() {
        if (users.isEmpty()) {
            userList.getChildren().setAll(UiUtils.emptyState("No user records", "The server returned no users."));
            return;
        }
        List<Node> rows = new ArrayList<>();
        String currentUserId = ClientContext.get().session().getUserId();
        for (JsonObject user : users) {
            String id = AuctionData.value(user, "userId");
            String username = AuctionData.value(user, "username");
            String role = AuctionData.value(user, "role");
            String email = AuctionData.value(user, "email");
            VBox details = new VBox(3);
            Label name = new Label(username + "  ·  " + role);
            name.getStyleClass().add("inventory-name");
            Label meta = new Label(email + "  ·  ID " + shortId(id));
            meta.getStyleClass().add("inventory-meta");
            details.getChildren().addAll(name, meta);
            Region spacer = spacer();
            HBox row = new HBox(12, details, spacer);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");
            if ("ADMIN".equals(role) || id.equals(currentUserId)) {
                Label protectedLabel = new Label("PROTECTED");
                protectedLabel.getStyleClass().add("available-label");
                row.getChildren().add(protectedLabel);
            } else if ("SELLER".equals(role) && protectedSellerIds.contains(id)) {
                Label protectedLabel = new Label("HAS PRODUCT / AUCTION RECORDS");
                protectedLabel.getStyleClass().add("unavailable-label");
                row.getChildren().add(protectedLabel);
            } else {
                Button delete = actionButton("Delete user", true);
                delete.setOnAction(event -> confirmDeleteUser(id, username));
                row.getChildren().add(delete);
            }
            rows.add(row);
        }
        userList.getChildren().setAll(rows);
    }

    private void renderProducts() {
        if (products.isEmpty()) {
            productList.getChildren().setAll(UiUtils.emptyState("No product records", "No products have been created yet."));
            return;
        }
        List<Node> rows = new ArrayList<>();
        for (JsonObject product : products) {
            String id = AuctionData.value(product, "itemId");
            String nameValue = AuctionData.value(product, "name");
            VBox details = new VBox(3);
            Label name = new Label(nameValue);
            name.getStyleClass().add("inventory-name");
            Label meta = new Label(AuctionData.value(product, "type") + "  ·  "
                    + UiUtils.money(AuctionData.value(product, "startingPrice"))
                    + "  ·  Seller " + shortId(AuctionData.value(product, "sellerId")));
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
                Button delete = actionButton("Remove product", true);
                delete.setOnAction(event -> confirmDeleteProduct(id, nameValue));
                row.getChildren().add(delete);
            }
            rows.add(row);
        }
        productList.getChildren().setAll(rows);
    }

    private void renderAuctions() {
        if (auctions.isEmpty()) {
            auctionList.getChildren().setAll(UiUtils.emptyState("No auction records", "No auction sessions have been created yet."));
            return;
        }
        List<Node> rows = new ArrayList<>();
        for (JsonObject auction : auctions) {
            String id = AuctionData.value(auction, "auctionId");
            String status = AuctionData.value(auction, "status");
            String itemId = AuctionData.value(auction, "itemId");
            String productName = productNames.getOrDefault(itemId, "Product " + shortId(itemId));
            VBox details = new VBox(3);
            Label name = new Label(productName + "  ·  " + status);
            name.getStyleClass().add("inventory-name");
            Label meta = new Label("Start " + UiUtils.date(AuctionData.value(auction, "startTime"))
                    + "  ·  End " + UiUtils.date(AuctionData.value(auction, "endTime"))
                    + "  ·  ID " + shortId(id));
            meta.getStyleClass().add("inventory-meta");
            details.getChildren().addAll(name, meta);
            HBox row = new HBox(12, details, spacer());
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");
            if ("OPEN".equals(status)) {
                Button cancel = actionButton("Cancel upcoming", true);
                cancel.setOnAction(event -> confirmCancelAuction(id, productName));
                row.getChildren().add(cancel);
            } else {
                Label readOnly = new Label("READ ONLY");
                readOnly.getStyleClass().add("available-label");
                row.getChildren().add(readOnly);
            }
            rows.add(row);
        }
        auctionList.getChildren().setAll(rows);
    }

    private void confirmDeleteUser(String id, String username) {
        confirm("Delete user", "Delete account '" + username + "'? This action cannot be undone.",
                () -> send("DELETE_USER", "userId", id));
    }

    private void confirmDeleteProduct(String id, String name) {
        confirm("Remove product", "Remove '" + name + "'? Products linked to auctions are protected.",
                () -> send("ADMIN_DELETE_PRODUCT", "itemId", id));
    }

    private void confirmCancelAuction(String id, String name) {
        confirm("Cancel auction", "Cancel the upcoming auction for '" + name + "'?", 
                () -> send("ADMIN_CANCEL_AUCTION", "auctionId", id));
    }

    private void confirm(String title, String message, Runnable action) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.CANCEL, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait().ifPresent(button -> {
            if (button == ButtonType.OK) action.run();
        });
    }

    private void send(String command, String field, String value) {
        JsonObject data = new JsonObject();
        data.addProperty(field, value);
        ClientContext.get().api().send(command, data).whenComplete((response, error) -> Platform.runLater(() -> {
            if (error != null) {
                UiUtils.alert(Alert.AlertType.ERROR, "Request failed", message(error));
            } else if (!response.isSuccess()) {
                UiUtils.alert(Alert.AlertType.WARNING, "Action not completed", response.getMessage());
            } else {
                UiUtils.alert(Alert.AlertType.INFORMATION, "Success", response.getMessage());
                refresh();
            }
        }));
    }

    private void showLoadError(Throwable error) {
        String detail = message(error);
        userList.getChildren().setAll(UiUtils.emptyState("User management unavailable", detail));
        productList.getChildren().setAll(UiUtils.emptyState("Product management unavailable", detail));
        auctionList.getChildren().setAll(UiUtils.emptyState("Auction management unavailable", detail));
        userCount.setText("—"); auctionCount.setText("—"); productCount.setText("—");
    }

    private static List<JsonObject> objects(JsonArray array) {
        List<JsonObject> result = new ArrayList<>();
        for (int index = 0; index < array.size(); index++) {
            if (array.get(index).isJsonObject()) result.add(array.get(index).getAsJsonObject());
        }
        return result;
    }

    private static Button actionButton(String label, boolean destructive) {
        Button button = new Button(label);
        button.getStyleClass().add("button-ghost");
        if (destructive) button.setStyle("-fx-text-fill: #A45F53;");
        return button;
    }

    private static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, javafx.scene.layout.Priority.ALWAYS);
        return region;
    }

    private static String shortId(String id) {
        if (id == null || id.isBlank()) return "—";
        return id.length() > 12 ? id.substring(0, 12) + "…" : id;
    }

    private static String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "Unexpected network error." : cause.getMessage();
    }

    private record AdminData(com.auction.common.protocol.Response users,
                             com.auction.common.protocol.Response products,
                             com.auction.common.protocol.Response auctions) {
        private AdminData(com.auction.common.protocol.Response users,
                          com.auction.common.protocol.Response products) {
            this(users, products, null);
        }
    }
}
