package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.util.UiUtils;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

public final class LoginController {
    @FXML private Label endpointLabel;
    @FXML private TextField usernameField;
    @FXML private VBox passwordHost;
    @FXML private PasswordField passwordField;
    @FXML private Button loginButton;
    @FXML private Label statusLabel;

    @FXML
    private void initialize() {
        var api = ClientContext.get().api();
        var mode = ClientContext.get().app().getActiveRuntimeMode();
        endpointLabel.setText(mode.name() + " · " + api.getHost() + ":" + api.getPort());

        passwordHost.getChildren().remove(passwordField);
        passwordHost.getChildren().add(UiUtils.wrapPasswordWithToggle(passwordField));
    }

    @FXML
    private void handleLogin() {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = passwordField.getText() == null ? "" : passwordField.getText();
        if (username.isBlank() || password.isBlank()) {
            statusLabel.getStyleClass().setAll("form-status");
            statusLabel.setText("Enter your username and password to continue.");
            return;
        }
        loginButton.setDisable(true);
        statusLabel.getStyleClass().setAll("muted-small");
        statusLabel.setText("Authenticating securely with server…");

        JsonObject data = new JsonObject();
        data.addProperty("username", username);
        data.addProperty("password", password);

        ClientContext.get().api().send("LOGIN", data).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    loginButton.setDisable(false);
                    if (error != null) {
                        statusLabel.getStyleClass().setAll("form-status");
                        statusLabel.setText(UiUtils.rootMessage(error));
                    } else if (!response.isSuccess()) {
                        statusLabel.getStyleClass().setAll("form-status");
                        statusLabel.setText(response.getMessage());
                    } else {
                        ClientContext.get().session().startSession(response.getData());
                        ClientContext.get().app().showMain();
                    }
                }));
    }

    @FXML
    private void openRegister() {
        ClientContext.get().app().showRegister();
    }

    @FXML
    private void switchServer() {
        ClientContext.get().app().showWelcomeSelector();
    }

    @FXML
    private void openSettings() {
        ClientContext.get().app().openStartupSettingsDialog(true);
    }
}
