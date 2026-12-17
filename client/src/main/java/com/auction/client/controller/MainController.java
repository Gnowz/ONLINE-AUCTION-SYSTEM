package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.util.UiUtils;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MainController {
    @FXML private VBox contentHost;
    @FXML private Label pageTitle;
    @FXML private Label pageSubtitle;
    @FXML private Label userNameLabel;
    @FXML private Label userRoleLabel;
    @FXML private Label connectionLabel;
    @FXML private Label connectionDot;
    @FXML private Label eventNotice;
    @FXML private Button dashboardNav;
    @FXML private Button marketplaceNav;
    @FXML private Button sellerNav;
    @FXML private Button adminNav;

    private final Map<String, String[]> pageDefinitions = new LinkedHashMap<>();
    private String currentPage = "dashboard";

    @FXML
    private void initialize() {
        pageDefinitions.put("dashboard", new String[]{"dashboard-view.fxml", "Overview", "Your auction house at a glance"});
        pageDefinitions.put("marketplace", new String[]{"marketplace-view.fxml", "Marketplace", "Discover and participate in live auctions"});
        pageDefinitions.put("seller", new String[]{"seller-view.fxml", "Seller studio", "Your products and auction listings"});
        pageDefinitions.put("admin", new String[]{"admin-view.fxml", "Administration", "System overview and capability status"});
        pageDefinitions.put("account", new String[]{"account-view.fxml", "My account", "Your account identity and session"});

        String role = ClientContext.get().session().getRole();
        userNameLabel.setText(ClientContext.get().session().getUsername());
        userRoleLabel.setText(role == null ? "" : role);
        boolean seller = "SELLER".equals(role);
        boolean admin = "ADMIN".equals(role);
        sellerNav.setVisible(seller); sellerNav.setManaged(seller);
        adminNav.setVisible(admin); adminNav.setManaged(admin);
        connectionLabel.setText(ClientContext.get().api().isConnected() ? "Connected to server" : "Connecting to server");
        connectionDot.setStyle(ClientContext.get().api().isConnected() ? "-fx-text-fill: #72B58C;" : "-fx-text-fill: #D4A853;");
    }

    public void showPage(String page) {
        String[] definition = pageDefinitions.get(page);
        if (definition == null) return;
        String role = ClientContext.get().session().getRole();
        if ("seller".equals(page) && !"SELLER".equals(role)) return;
        if ("admin".equals(page) && !"ADMIN".equals(role)) return;
        currentPage = page;
        pageTitle.setText(definition[1]);
        pageSubtitle.setText(definition[2]);
        setActive(page);
        try {
            FXMLLoader loader = new FXMLLoader(MainController.class.getResource(
                    "/com/auction/client/views/" + definition[0]));
            Parent root = loader.load();
            contentHost.getChildren().setAll(root);
            eventNotice.setText("");
        } catch (IOException exception) {
            contentHost.getChildren().setAll(UiUtils.emptyState("Page unavailable", exception.getMessage()));
        }
    }

    public void refreshCurrentPage() {
        String page = currentPage;
        Platform.runLater(() -> showPage(page));
    }

    public void refreshIdentity() {
        userNameLabel.setText(ClientContext.get().session().getUsername());
        userRoleLabel.setText(ClientContext.get().session().getRole());
    }

    public void showNotice(String text) { eventNotice.setText(text); }

    private void setActive(String page) {
        dashboardNav.getStyleClass().remove("active");
        marketplaceNav.getStyleClass().remove("active");
        sellerNav.getStyleClass().remove("active");
        adminNav.getStyleClass().remove("active");
        switch (page) {
            case "dashboard" -> dashboardNav.getStyleClass().add("active");
            case "marketplace" -> marketplaceNav.getStyleClass().add("active");
            case "seller" -> sellerNav.getStyleClass().add("active");
            case "admin" -> adminNav.getStyleClass().add("active");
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
        JsonObject empty = new JsonObject();
        ClientContext.get().api().send("LOGOUT", empty).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    ClientContext.get().session().clear();
                    ClientContext.get().app().showLogin();
                }));
    }
}
