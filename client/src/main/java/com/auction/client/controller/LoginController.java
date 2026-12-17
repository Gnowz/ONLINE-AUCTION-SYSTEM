package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public final class LoginController {
    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Button loginButton;
    @FXML private Label statusLabel;

    @FXML
    private void handleLogin() {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = passwordField.getText() == null ? "" : passwordField.getText();
        if (username.isBlank() || password.isBlank()) {
            statusLabel.setText("Enter your username and password to continue.");
            return;
        }
        loginButton.setDisable(true);
        statusLabel.setText("Connecting securely…");
        JsonObject data = new JsonObject();
        data.addProperty("username", username);
        data.addProperty("password", password);
        ClientContext.get().api().send("LOGIN", data).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    loginButton.setDisable(false);
                    if (error != null) {
                        statusLabel.setText(message(error));
                    } else if (!response.isSuccess()) {
                        statusLabel.setText(response.getMessage());
                    } else {
                        ClientContext.get().session().startSession(response.getData());
                        ClientContext.get().app().showMain();
                    }
                }));
    }

    @FXML private void openRegister() { ClientContext.get().app().showRegister(); }

    private static String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "Unable to reach the auction server." : cause.getMessage();
    }
}
