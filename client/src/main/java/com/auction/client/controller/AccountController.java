package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionData;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class AccountController implements RefreshableView {
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,50}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    @FXML private Label accountAvatar;
    @FXML private Label accountUsername;
    @FXML private Label accountRole;
    @FXML private Label accountShopName;
    @FXML private Label accountId;
    @FXML private Label participatedMetric;
    @FXML private Label leadingMetric;
    @FXML private Label wonMetric;
    @FXML private TextField usernameField;
    @FXML private TextField emailField;
    @FXML private Label profileStatus;
    @FXML private VBox currentPwdHost;
    @FXML private PasswordField currentPasswordField;
    @FXML private VBox newPwdHost;
    @FXML private PasswordField newPasswordField;
    @FXML private VBox confirmPwdHost;
    @FXML private PasswordField confirmPasswordField;
    @FXML private Label passwordStatus;
    @FXML private VBox autoBidsSection;
    @FXML private VBox activeAutoBidsList;
    @FXML private VBox recentUserBidsList;

    @FXML
    private void initialize() {
        currentPwdHost.getChildren().remove(currentPasswordField);
        currentPwdHost.getChildren().add(UiUtils.wrapPasswordWithToggle(currentPasswordField));
        newPwdHost.getChildren().remove(newPasswordField);
        newPwdHost.getChildren().add(UiUtils.wrapPasswordWithToggle(newPasswordField));
        confirmPwdHost.getChildren().remove(confirmPasswordField);
        confirmPwdHost.getChildren().add(UiUtils.wrapPasswordWithToggle(confirmPasswordField));

        boolean isBidder = "BIDDER".equals(ClientContext.get().session().getRole());
        autoBidsSection.setVisible(isBidder);
        autoBidsSection.setManaged(isBidder);

        refreshAccountView();
        loadPersonalActivity();
    }

    @Override
    public void onRealtimeEvent(Response event) {
        loadPersonalActivity();
    }

    @FXML
    private void openConnectionSettings() {
        ClientContext.get().app().openStartupSettingsDialog(false);
    }

    @FXML
    private void handleUpdateProfile() {
        String username = text(usernameField);
        String email = text(emailField);
        profileStatus.getStyleClass().setAll("form-status");
        if (!USERNAME.matcher(username).matches()) {
            profileStatus.setText("Username must be 3–50 characters (letters, numbers, dot, underscore, or hyphen).");
            return;
        }
        if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
            profileStatus.setText("Enter a valid email address.");
            return;
        }

        JsonObject request = new JsonObject();
        request.addProperty("username", username);
        request.addProperty("email", email);
        profileStatus.setText("Saving profile…");
        ClientContext.get().api().send("UPDATE_PROFILE", request).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    if (error != null) {
                        profileStatus.setText(UiUtils.rootMessage(error));
                    } else if (!response.isSuccess()) {
                        profileStatus.setText(response.getMessage());
                    } else {
                        ClientContext.get().session().startSession(response.getData());
                        ClientContext.get().app().refreshIdentity();
                        profileStatus.getStyleClass().setAll("form-status-ok");
                        profileStatus.setText("Profile updated.");
                        refreshAccountView();
                    }
                }));
    }

    @FXML
    private void handleChangePassword() {
        String current = currentPasswordField.getText() == null ? "" : currentPasswordField.getText();
        String next = newPasswordField.getText() == null ? "" : newPasswordField.getText();
        String confirm = confirmPasswordField.getText() == null ? "" : confirmPasswordField.getText();
        passwordStatus.getStyleClass().setAll("form-status");
        if (current.isEmpty()) {
            passwordStatus.setText("Enter your current password.");
            return;
        }
        if (next.length() < 8 || next.length() > 1024) {
            passwordStatus.setText("New password must contain between 8 and 1024 characters.");
            return;
        }
        if (!next.equals(confirm)) {
            passwordStatus.setText("New password and confirmation do not match.");
            return;
        }

        JsonObject request = new JsonObject();
        request.addProperty("currentPassword", current);
        request.addProperty("newPassword", next);
        passwordStatus.setText("Updating password…");
        ClientContext.get().api().send("CHANGE_PASSWORD", request).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    if (error != null) {
                        passwordStatus.setText(UiUtils.rootMessage(error));
                    } else if (!response.isSuccess()) {
                        passwordStatus.setText(response.getMessage());
                    } else {
                        currentPasswordField.clear();
                        newPasswordField.clear();
                        confirmPasswordField.clear();
                        passwordStatus.getStyleClass().setAll("form-status-ok");
                        passwordStatus.setText("Password changed.");
                    }
                }));
    }

    @FXML
    private void handleLogout() {
        ClientContext.get().api().send("LOGOUT", new JsonObject()).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    ClientContext.get().session().clear();
                    ClientContext.get().app().showLogin();
                }));
    }

    private void loadPersonalActivity() {
        ClientContext.get().api().send("GET_MY_ACTIVITY", new JsonObject()).whenComplete((res, err) ->
                Platform.runLater(() -> {
                    if (err != null || res == null || !res.isSuccess()) {
                        return;
                    }
                    JsonObject data = res.getData();
                    participatedMetric.setText(String.valueOf(UiUtils.integer(data, "participatedCount", 0)));
                    leadingMetric.setText(String.valueOf(UiUtils.integer(data, "leadingCount", 0)));
                    wonMetric.setText(String.valueOf(UiUtils.integer(data, "wonCount", 0)));

                    renderAutoBids(AuctionData.array(data, "autoBids"));
                    renderRecentBids(AuctionData.array(data, "recentBids"));
                }));
    }

    private void renderAutoBids(JsonArray autoBids) {
        if (autoBids.isEmpty()) {
            Label none = new Label("You have no active automatic proxy bids. Open any live lot in Marketplace to set a private ceiling.");
            none.getStyleClass().add("muted");
            none.setWrapText(true);
            activeAutoBidsList.getChildren().setAll(none);
            return;
        }
        List<HBox> rows = new ArrayList<>();
        for (int i = 0; i < autoBids.size(); i++) {
            JsonObject ab = autoBids.get(i).getAsJsonObject();
            String auctionId = UiUtils.value(ab, "auctionId");
            Label title = new Label(UiUtils.value(ab, "productName"));
            title.getStyleClass().add("inventory-name");
            Label status = new Label(UiUtils.bool(ab, "isLeading") ? "LEADING" : "OUTBID");
            status.getStyleClass().add(UiUtils.bool(ab, "isLeading") ? "badge-leading" : "status-other");

            Label meta = new Label("Your Private Max: " + UiUtils.money(UiUtils.value(ab, "maxAmount"))
                    + "  ·  Current Public Bid: " + UiUtils.money(UiUtils.value(ab, "currentPrice")));
            meta.getStyleClass().add("inventory-meta");

            VBox left = new VBox(3, new HBox(8, title, status), meta);
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Button cancelBtn = new Button("Cancel Proxy");
            cancelBtn.getStyleClass().add("button-danger");
            cancelBtn.setOnAction(e -> {
                JsonObject req = new JsonObject();
                req.addProperty("auctionId", auctionId);
                ClientContext.get().api().send("CANCEL_AUTO_BID", req)
                        .whenComplete((r, ex) -> Platform.runLater(this::loadPersonalActivity));
            });

            HBox row = new HBox(10, left, spacer, cancelBtn);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("bid-history-row");
            rows.add(row);
        }
        activeAutoBidsList.getChildren().setAll(rows);
    }

    private void renderRecentBids(JsonArray bids) {
        if (bids.isEmpty()) {
            Label none = new Label("No recorded bids yet.");
            none.getStyleClass().add("muted");
            recentUserBidsList.getChildren().setAll(none);
            return;
        }
        List<HBox> rows = new ArrayList<>();
        for (int i = 0; i < Math.min(10, bids.size()); i++) {
            JsonObject bid = bids.get(i).getAsJsonObject();
            Label name = new Label(UiUtils.value(bid, "productName"));
            name.getStyleClass().add("inventory-name");
            Label type = new Label("AUTO".equals(UiUtils.value(bid, "bidType")) ? "AUTO-PROXY" : "MANUAL");
            type.getStyleClass().add("AUTO".equals(UiUtils.value(bid, "bidType")) ? "badge-autobid" : "status-other");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Label amt = new Label(UiUtils.money(UiUtils.value(bid, "amount")));
            amt.setStyle("-fx-font-weight: 800;");
            Label ts = new Label(UiUtils.date(UiUtils.value(bid, "placedAt")));
            ts.getStyleClass().add("muted-small");

            HBox row = new HBox(10, name, type, spacer, amt, ts);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("bid-history-row");
            rows.add(row);
        }
        recentUserBidsList.getChildren().setAll(rows);
    }

    private void refreshAccountView() {
        var session = ClientContext.get().session();
        String uname = session.getUsername();
        accountAvatar.setText(uname == null || uname.isBlank()
                ? "U" : uname.substring(0, 1).toUpperCase(Locale.ROOT));
        accountUsername.setText(uname);
        accountRole.setText(session.getRole());
        boolean hasShop = "SELLER".equals(session.getRole())
                && session.getShopName() != null && !session.getShopName().isBlank();
        accountShopName.setText(hasShop ? "Shop · " + session.getShopName() : "");
        accountShopName.setVisible(hasShop);
        accountShopName.setManaged(hasShop);
        accountId.setText(session.getUserId());
        usernameField.setText(uname);
        emailField.setText(session.getEmail());
    }

    private static String text(TextField field) {
        return field.getText() == null ? "" : field.getText().trim();
    }
}
