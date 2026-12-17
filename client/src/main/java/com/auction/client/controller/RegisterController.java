package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.regex.Pattern;

public final class RegisterController {
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,50}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    @FXML private TextField usernameField;
    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private ComboBox<String> roleCombo;
    @FXML private VBox shopNameGroup;
    @FXML private TextField shopNameField;
    @FXML private Label statusLabel;
    @FXML private Button registerButton;

    @FXML
    private void initialize() {
        roleCombo.getItems().setAll("BIDDER", "SELLER");
        roleCombo.getSelectionModel().selectFirst();
        roleCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
            boolean seller = "SELLER".equals(newValue);
            shopNameGroup.setVisible(seller);
            shopNameGroup.setManaged(seller);
        });
    }

    @FXML
    private void handleRegister() {
        String username = text(usernameField);
        String email = text(emailField);
        String password = passwordField.getText() == null ? "" : passwordField.getText();
        String role = roleCombo.getValue();
        String shopName = text(shopNameField);

        if (!USERNAME.matcher(username).matches()) {
            statusLabel.setText("Username must be 3–50 characters: letters, numbers, dot, underscore or hyphen.");
            return;
        }
        if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
            statusLabel.setText("Enter a valid email address (up to 254 characters).");
            return;
        }
        if (password.length() < 8 || password.length() > 1024) {
            statusLabel.setText("Password must contain between 8 and 1024 characters.");
            return;
        }
        if ("SELLER".equals(role) && (shopName.isBlank() || shopName.length() > 100)) {
            statusLabel.setText("Seller shop name is required and must be at most 100 characters.");
            return;
        }

        JsonObject data = new JsonObject();
        data.addProperty("username", username);
        data.addProperty("email", email);
        data.addProperty("password", password);
        data.addProperty("role", role);
        if ("SELLER".equals(role)) data.addProperty("shopName", shopName);

        registerButton.setDisable(true);
        statusLabel.setText("Creating your account…");
        ClientContext.get().api().send("REGISTER", data).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    registerButton.setDisable(false);
                    if (error != null) {
                        statusLabel.setText(message(error));
                    } else if (!response.isSuccess()) {
                        statusLabel.setText(response.getMessage());
                    } else {
                        statusLabel.setStyle("-fx-text-fill: #24734F;");
                        statusLabel.setText("Account created. Please sign in to start your session.");
                        registerButton.setDisable(true);
                        javafx.animation.PauseTransition pause = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(1.1));
                        pause.setOnFinished(event -> ClientContext.get().app().showLogin());
                        pause.play();
                    }
                }));
    }

    @FXML private void openLogin() { ClientContext.get().app().showLogin(); }

    private static String text(TextField field) { return field.getText() == null ? "" : field.getText().trim(); }
    private static String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "Unable to reach the auction server." : cause.getMessage();
    }
}
