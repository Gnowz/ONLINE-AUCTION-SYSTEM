package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class MainController {
    @FXML private VBox contentHost;
    @FXML private Label pageTitle;
    @FXML private Label pageSubtitle;
    @FXML private Label userNameLabel;
    @FXML private Label userRoleLabel;
    @FXML private Label avatarBadge;
    @FXML private Label connectionLabel;
    @FXML private Label connectionDot;
    @FXML private Label eventNotice;
    @FXML private HBox disconnectBanner;
    @FXML private Label disconnectText;
    @FXML private Button reconnectButton;
    @FXML private Button dashboardNav;
    @FXML private Button marketplaceNav;
    @FXML private Button sellerNav;
    @FXML private Button adminNav;
    @FXML private Button accountNav;

    private final Map<String, String[]> pageDefinitions = new LinkedHashMap<>();
    private String currentPage = "dashboard";
    private Object currentPageController;

    @FXML
    private void initialize() {
        pageDefinitions.put("dashboard", new String[]{
                "dashboard-view.fxml", "Overview", "Live auction metrics, activity, and featured lots"});
        pageDefinitions.put("marketplace", new String[]{
                "marketplace-view.fxml", "Marketplace", "Browse, search, filter, and bid on live auctions"});
        pageDefinitions.put("seller", new String[]{
                "seller-view.fxml", "Seller Studio", "Manage product catalog and schedule auctions (UTC+7)"});
        pageDefinitions.put("admin", new String[]{
                "admin-view.fxml", "Administration", "Guarded user, catalog, auction, and system governance"});
        pageDefinitions.put("account", new String[]{
                "account-view.fxml", "My Account", "Profile, password security, and personal bidding activity"});

        refreshIdentity();
        String role = ClientContext.get().session().getRole();
        boolean seller = "SELLER".equals(role);
        boolean admin = "ADMIN".equals(role);
        sellerNav.setVisible(seller);
        sellerNav.setManaged(seller);
        adminNav.setVisible(admin);
        adminNav.setManaged(admin);

        eventNotice.setVisible(false);
        eventNotice.setManaged(false);
        updateConnectionState(ClientContext.get().api().isConnected());
    }

    public void showPage(String page) {
        String[] definition = pageDefinitions.get(page);
        if (definition == null) {
            return;
        }
        String role = ClientContext.get().session().getRole();
        if ("seller".equals(page) && !"SELLER".equals(role)) {
            return;
        }
        if ("admin".equals(page) && !"ADMIN".equals(role)) {
            return;
        }
        currentPage = page;
        pageTitle.setText(definition[1]);
        pageSubtitle.setText(definition[2]);
        setActiveNav(page);
        try {
            FXMLLoader loader = new FXMLLoader(MainController.class.getResource(
                    "/com/auction/client/views/" + definition[0]));
            Parent root = loader.load();
            currentPageController = loader.getController();
            contentHost.getChildren().setAll(root);
        } catch (IOException exception) {
            currentPageController = null;
            contentHost.getChildren().setAll(UiUtils.emptyState("Page unavailable", exception.getMessage()));
        }
    }

    public void onServerBroadcast(Response event) {
        if (event == null || event.getEventType() == null) {
            return;
        }
        String friendly = switch (event.getEventType()) {
            case "BID_UPDATED" -> "Live bid placed · " + UiUtils.money(UiUtils.value(event.getData(), "currentPrice"));
            case "AUTO_BID_UPDATED" -> "Automatic proxy bid updated price · "
                    + UiUtils.money(UiUtils.value(event.getData(), "currentPrice"));
            case "AUCTION_EXTENDED" -> "Anti-sniping extended lot timer (+120s)";
            case "AUCTION_COMPLETED" -> "An auction session has completed";
            case "AUCTION_UPDATED" -> "An upcoming auction is now LIVE";
            case "AUCTION_CREATED" -> "New auction scheduled in marketplace";
            case "AUCTION_CANCELLED" -> "Upcoming auction canceled by administrator";
            default -> "Live update: " + event.getEventType().replace('_', ' ').toLowerCase(Locale.ROOT);
        };
        showNotice(friendly);

        if (currentPageController instanceof RefreshableView refreshable) {
            refreshable.onRealtimeEvent(event);
        }
    }

    public void refreshCurrentPage() {
        Platform.runLater(() -> {
            if (currentPageController instanceof RefreshableView refreshable) {
                refreshable.onRealtimeEvent(null);
            } else {
                showPage(currentPage);
            }
        });
    }

    public void refreshIdentity() {
        String uname = ClientContext.get().session().getUsername();
        String role = ClientContext.get().session().getRole();
        userNameLabel.setText(uname == null || uname.isBlank() ? "User" : uname);
        userRoleLabel.setText(role == null ? "" : role);
        avatarBadge.setText(uname == null || uname.isBlank()
                ? "U" : uname.substring(0, 1).toUpperCase(Locale.ROOT));
    }

    public void updateConnectionState(boolean connected) {
        var api = ClientContext.get().api();
        var mode = ClientContext.get().app().getActiveRuntimeMode();
        if (connected) {
            connectionLabel.setText(mode.name() + " · " + api.getHost() + ":" + api.getPort());
            connectionDot.setStyle("-fx-text-fill: #34D399;");
            disconnectBanner.setVisible(false);
            disconnectBanner.setManaged(false);
        } else {
            connectionLabel.setText("Disconnected (" + api.getHost() + ":" + api.getPort() + ")");
            connectionDot.setStyle("-fx-text-fill: #F87171;");
            disconnectText.setText("Connection to " + api.getHost() + ":" + api.getPort()
                    + " lost. Live auction figures may be stale until you reconnect.");
            disconnectBanner.setVisible(true);
            disconnectBanner.setManaged(true);
        }
    }

    @FXML
    private void handleReconnect() {
        reconnectButton.setDisable(true);
        reconnectButton.setText("Reconnecting…");
        ClientContext.get().api().reconnectAsync().whenComplete((ignored, error) ->
                Platform.runLater(() -> {
                    reconnectButton.setDisable(false);
                    reconnectButton.setText("Reconnect");
                    if (error != null) {
                        UiUtils.alert(Alert.AlertType.ERROR, "Reconnection failed",
                                "Server is still unreachable: " + UiUtils.rootMessage(error));
                        return;
                    }
                    // A new TCP connection requires re-authentication on the authoritative server.
                    ClientContext.get().session().clear();
                    UiUtils.alert(Alert.AlertType.INFORMATION, "Reconnected to Server",
                            "TCP connection restored. Please sign in again to resume an authenticated session.");
                    ClientContext.get().app().showLogin();
                }));
    }

    public void showNotice(String text) {
        if (text == null || text.isBlank()) {
            eventNotice.setVisible(false);
            eventNotice.setManaged(false);
            return;
        }
        eventNotice.setText(text);
        eventNotice.setVisible(true);
        eventNotice.setManaged(true);
        PauseTransition clear = new PauseTransition(Duration.seconds(6));
        String snapshot = text;
        clear.setOnFinished(e -> {
            if (snapshot.equals(eventNotice.getText())) {
                eventNotice.setVisible(false);
                eventNotice.setManaged(false);
            }
        });
        clear.play();
    }

    private void setActiveNav(String page) {
        dashboardNav.getStyleClass().remove("active");
        marketplaceNav.getStyleClass().remove("active");
        sellerNav.getStyleClass().remove("active");
        adminNav.getStyleClass().remove("active");
        accountNav.getStyleClass().remove("active");
        switch (page) {
            case "dashboard" -> dashboardNav.getStyleClass().add("active");
            case "marketplace" -> marketplaceNav.getStyleClass().add("active");
            case "seller" -> sellerNav.getStyleClass().add("active");
            case "admin" -> adminNav.getStyleClass().add("active");
            case "account" -> accountNav.getStyleClass().add("active");
            default -> { }
        }
    }

    @FXML private void openDashboard() { showPage("dashboard"); }
    @FXML private void openMarketplace() { showPage("marketplace"); }
    @FXML private void openSeller() { showPage("seller"); }
    @FXML private void openAdmin() { showPage("admin"); }
    @FXML private void openAccount() { showPage("account"); }

    @FXML
    private void handleLogout() {
        ClientContext.get().api().send("LOGOUT", new JsonObject()).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    ClientContext.get().session().clear();
                    ClientContext.get().app().showLogin();
                }));
    }
}
