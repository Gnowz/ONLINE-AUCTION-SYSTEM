package com.auction.client.app;

import com.auction.client.controller.MainController;
import com.auction.client.network.AuctionApiClient;
import com.auction.client.session.SessionManager;
import com.auction.common.protocol.Response;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;

public final class AuctionApp extends Application {
    private Stage stage;
    private Scene scene;
    private AuctionApiClient api;
    private MainController mainController;

    @Override
    public void start(Stage primaryStage) throws IOException {
        stage = primaryStage;
        String host = System.getProperty("auction.host", "127.0.0.1");
        int port = Integer.getInteger("auction.port", 5000);
        SessionManager session = new SessionManager();
        api = new AuctionApiClient(host, port, this::handleServerEvent);
        ClientContext.install(new ClientContext(this, api, session));

        scene = new Scene(loadView("login-view.fxml"), 1440, 900);
        addStylesheet(scene);
        stage.setTitle("Aurelia — Online Auction House");
        stage.setMinWidth(1120);
        stage.setMinHeight(740);
        stage.setScene(scene);
        stage.show();

        api.connectAsync().exceptionally(error -> {
            System.err.println("Auction server is not reachable yet: " + rootMessage(error));
            return null;
        });
    }

    public void showLogin() {
        try {
            mainController = null;
            scene.setRoot(loadView("login-view.fxml"));
        } catch (IOException exception) {
            showFatalError(exception);
        }
    }

    public void showRegister() {
        try {
            scene.setRoot(loadView("register-view.fxml"));
        } catch (IOException exception) {
            showFatalError(exception);
        }
    }

    public void refreshIdentity() {
        if (mainController != null) mainController.refreshIdentity();
    }

    public void showMain() {
        try {
            FXMLLoader loader = loader("main-view.fxml");
            Parent root = loader.load();
            mainController = loader.getController();
            ClientContext.get().navigation().attach(mainController);
            scene.setRoot(root);
            mainController.showPage("dashboard");
        } catch (IOException exception) {
            showFatalError(exception);
        }
    }

    private Parent loadView(String file) throws IOException {
        return loader(file).load();
    }

    private FXMLLoader loader(String file) {
        FXMLLoader loader = new FXMLLoader(AuctionApp.class.getResource(
                "/com/auction/client/views/" + file));
        return loader;
    }

    private void addStylesheet(Scene targetScene) {
        targetScene.getStylesheets().add(AuctionApp.class.getResource(
                "/com/auction/client/css/app.css").toExternalForm());
    }

    private void handleServerEvent(Response response) {
        if (response == null || !"BID_UPDATED".equals(response.getEventType())) return;
        Platform.runLater(() -> {
            if (mainController != null) {
                mainController.refreshCurrentPage();
                Platform.runLater(() -> {
                    if (mainController != null) {
                        mainController.showNotice("A new bid was placed · auction data refreshed");
                    }
                });
            }
        });
    }

    private void showFatalError(Exception exception) {
        System.err.println("Could not load the JavaFX view: " + exception.getMessage());
        Platform.exit();
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }

    @Override
    public void stop() {
        if (api != null) api.close();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
