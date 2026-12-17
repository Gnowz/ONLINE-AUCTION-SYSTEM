package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

import java.util.regex.Pattern;

public final class AccountController {
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,50}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    @FXML private Label accountUsername;
    @FXML private Label accountRole;
    @FXML private Label accountShopName;
    @FXML private Label accountId;
    @FXML private TextField usernameField;
    @FXML private TextField emailField;
    @FXML private Label profileStatus;
    @FXML private PasswordField currentPasswordField;
    @FXML private PasswordField newPasswordField;
    @FXML private PasswordField confirmPasswordField;
    @FXML private Label passwordStatus;

    @FXML
    private void initialize() {
        refreshAccountView();
    }

    @FXML
    private void handleUpdateProfile() {
        String username = text(usernameField);
        String email = text(emailField);
        if (!USERNAME.matcher(username).matches()) {
            profileStatus.setText("Username must be 3–50 characters using letters, numbers, dot, underscore or hyphen.");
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
                        profileStatus.setText(message(error));
                    } else if (!response.isSuccess()) {
                        profileStatus.setText(response.getMessage());
                    } else {
                        ClientContext.get().session().startSession(response.getData());
                        ClientContext.get().app().refreshIdentity();
                        profileStatus.setStyle("-fx-text-fill: #24734F;");
                        profileStatus.setText("Profile updated successfully.");
                        refreshAccountView();
                    }
                }));
    }

    @FXML
    private void handleChangePassword() {
        String current = currentPasswordField.getText() == null ? "" : currentPasswordField.getText();
        String next = newPasswordField.getText() == null ? "" : newPasswordField.getText();
        String confirm = confirmPasswordField.getText() == null ? "" : confirmPasswordField.getText();
        if (current.isEmpty()) {
            passwordStatus.setText("Enter your current password.");
            return;
        }
        if (next.length() < 8 || next.length() > 1024) {
            passwordStatus.setText("New password must contain between 8 and 1024 characters.");
            return;
        }
        if (!next.equals(confirm)) {
            passwordStatus.setText("The new password and confirmation do not match.");
            return;
        }

        JsonObject request = new JsonObject();
        request.addProperty("currentPassword", current);
        request.addProperty("newPassword", next);
        passwordStatus.setText("Updating password…");
        ClientContext.get().api().send("CHANGE_PASSWORD", request).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    if (error != null) {
                        passwordStatus.setText(message(error));
                    } else if (!response.isSuccess()) {
                        passwordStatus.setText(response.getMessage());
                    } else {
                        currentPasswordField.clear();
                        newPasswordField.clear();
                        confirmPasswordField.clear();
                        passwordStatus.setStyle("-fx-text-fill: #24734F;");
                        passwordStatus.setText("Password changed successfully.");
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

    private void refreshAccountView() {
        var session = ClientContext.get().session();
        accountUsername.setText(session.getUsername());
        accountRole.setText(session.getRole());
        accountShopName.setText(session.getShopName() == null || session.getShopName().isBlank()
                ? "" : "Shop · " + session.getShopName());
        accountShopName.setVisible("SELLER".equals(session.getRole()) && session.getShopName() != null
                && !session.getShopName().isBlank());
        accountShopName.setManaged(accountShopName.isVisible());
        accountId.setText(session.getUserId());
        usernameField.setText(session.getUsername());
        emailField.setText(session.getEmail());
    }

    private static String text(TextField field) {
        return field.getText() == null ? "" : field.getText().trim();
    }

    private static String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "The request could not be completed." : cause.getMessage();
    }
}
