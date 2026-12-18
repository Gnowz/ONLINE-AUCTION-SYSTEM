package com.auction.client.app;

import com.auction.client.component.StartupSettingsDialog;
import com.auction.client.config.AppConfig;
import com.auction.client.config.AppConfigService;
import com.auction.client.config.StartupMode;
import com.auction.client.controller.MainController;
import com.auction.client.network.AuctionApiClient;
import com.auction.client.session.SessionManager;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.auction.server.ServerMain;
import com.auction.server.network.SocketServer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

public final class AuctionApp extends Application {
    private Stage stage;
    private Scene scene;
    private AppConfigService configService;
    private AppConfig activeConfig;
    private AuctionApiClient api;
    private SocketServer embeddedServer;
    private MainController mainController;
    private StartupMode activeRuntimeMode = StartupMode.SELECT;

    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        this.configService = new AppConfigService();
        this.activeConfig = configService.load();

        this.scene = new Scene(new StackPane(), 1440, 900);
        addStylesheet(scene);
        loadWindowIcon(stage);

        stage.setTitle("Aurelia — Online Auction Platform");
        stage.setMinWidth(980);
        stage.setMinHeight(680);
        stage.setScene(scene);
        stage.setOnCloseRequest(event -> shutdown());
        stage.show();

        executeConfiguredStartup(activeConfig);
    }

    public void executeConfiguredStartup(AppConfig config) {
        this.activeConfig = config;
        switch (config.getStartupMode()) {
            case HOST -> startHostWorkflow(config);
            case JOIN -> {
                String validationError = AppConfigService.validateJoinHost(config.getServerHost());
                if (validationError != null) {
                    showConnectionFailureView(
                            StartupMode.JOIN,
                            "Invalid Join Configuration",
                            validationError,
                            () -> showJoinForm(config)
                    );
                } else {
                    startJoinWorkflow(config.getServerHost(), config.getServerPort());
                }
            }
            case SELECT -> showWelcomeSelector();
        }
    }

    public void showWelcomeSelector() {
        stopActiveNetworkResources();
        activeRuntimeMode = StartupMode.SELECT;

        VBox shell = new VBox(24);
        shell.setId("startupWelcomeView");
        shell.getStyleClass().add("startup-shell");
        shell.setMaxWidth(840);
        shell.setAlignment(Pos.CENTER_LEFT);

        HBox topRow = new HBox(12);
        topRow.setAlignment(Pos.CENTER_LEFT);
        Label badge = new Label("A");
        badge.getStyleClass().add("brand-mark");
        VBox brandBox = new VBox(2);
        Label brandTitle = new Label("AURELIA AUCTION HOUSE");
        brandTitle.getStyleClass().add("brand-name");
        Label brandSub = new Label("JAVA 25 · AUTHORITATIVE REALTIME PLATFORM");
        brandSub.getStyleClass().add("brand-caption");
        brandBox.getChildren().addAll(brandTitle, brandSub);
        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        Button settingsBtn = new Button("⚙  Startup Settings");
        settingsBtn.setId("startupSettingsButton");
        settingsBtn.getStyleClass().add("button-outline");
        settingsBtn.setOnAction(e -> openStartupSettingsDialog(true));
        topRow.getChildren().addAll(badge, brandBox, topSpacer, settingsBtn);

        Label title = new Label("Connect to your auction room.");
        title.getStyleClass().add("startup-title-light");
        Label subtitle = new Label("Host the authoritative server on this computer or join a teammate's Host over LAN or Radmin VPN.");
        subtitle.getStyleClass().add("startup-copy-light");
        subtitle.setWrapText(true);

        VBox hostCard = buildModeCard(
                "hostModeButton",
                "Host a Server",
                "Starts the embedded authoritative TCP server on port " + activeConfig.getServerPort()
                        + ", manages shared persistence, and connects this client to 127.0.0.1.",
                "Start Host Server →",
                () -> startHostWorkflow(activeConfig)
        );
        VBox joinCard = buildModeCard(
                "joinModeButton",
                "Join an Existing Server",
                "Connects as a participant to a reachable LAN or Radmin VPN Host address without starting a local server.",
                "Join Remote Host →",
                () -> showJoinForm(activeConfig)
        );
        HBox.setHgrow(hostCard, Priority.ALWAYS);
        HBox.setHgrow(joinCard, Priority.ALWAYS);
        HBox cardsRow = new HBox(18, hostCard, joinCard);

        List<String> localIps = AppConfigService.detectLocalShareableIpv4();
        String ipSummary = localIps.isEmpty()
                ? "No external LAN/VPN IPv4 detected yet. Verify Wi-Fi/Ethernet or Radmin VPN before inviting remote clients."
                : "Detected shareable IPv4 on this PC (for Host mode): " + String.join("  |  ", localIps)
                  + "   (Never share 127.0.0.1 with remote computers.)";
        Label networkHint = new Label(ipSummary);
        networkHint.getStyleClass().add("startup-copy-light");
        networkHint.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #94A3B8;");
        networkHint.setWrapText(true);
        VBox hintBox = new VBox(networkHint);
        hintBox.getStyleClass().add("startup-hint-box");

        shell.getChildren().addAll(topRow, new VBox(6, title, subtitle), cardsRow, hintBox);
        scene.setRoot(wrapOnDarkCanvas(shell));
    }

    private VBox buildModeCard(String buttonId, String heading, String copy, String actionText, Runnable action) {
        VBox card = new VBox(14);
        card.getStyleClass().add("startup-mode-card");
        Label h = new Label(heading);
        h.getStyleClass().add("startup-card-heading");
        Label desc = new Label(copy);
        desc.getStyleClass().add("startup-copy-light");
        desc.setWrapText(true);
        desc.setMinHeight(62);
        Button btn = new Button(actionText);
        btn.setId(buttonId);
        btn.getStyleClass().add("button-primary");
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setOnAction(e -> action.run());
        card.getChildren().addAll(h, desc, btn);
        return card;
    }

    private void showJoinForm(AppConfig config) {
        VBox panel = new VBox(16);
        panel.setId("startupJoinForm");
        panel.getStyleClass().add("startup-shell");
        panel.setMaxWidth(500);

        Label eyebrow = new Label("JOIN EXISTING SERVER");
        eyebrow.getStyleClass().add("eyebrow-light");
        Label title = new Label("Connect to Host Server");
        title.getStyleClass().add("startup-title-light");
        title.setStyle("-fx-font-size: 24px;");
        Label hint = new Label("Enter the Host computer's LAN IPv4 or Radmin VPN IPv4 address. Do not enter 0.0.0.0.");
        hint.getStyleClass().add("startup-copy-light");
        hint.setWrapText(true);

        Label hostLbl = new Label("Host IPv4 / Hostname");
        hostLbl.setStyle("-fx-text-fill: #E2E8F0; -fx-font-weight: 700; -fx-font-size: 11.5px;");
        TextField hostField = new TextField(config.getServerHost());
        hostField.setId("joinHostField");
        hostField.setPromptText("Example: LAN IP or Radmin VPN IPv4");
        hostField.getStyleClass().add("text-input");

        Label portLbl = new Label("TCP Port");
        portLbl.setStyle("-fx-text-fill: #E2E8F0; -fx-font-weight: 700; -fx-font-size: 11.5px;");
        TextField portField = new TextField(String.valueOf(config.getServerPort()));
        portField.setId("joinPortField");
        portField.setPromptText("5000");
        portField.getStyleClass().add("text-input");

        Label errorLabel = new Label("");
        errorLabel.setId("joinValidationLabel");
        errorLabel.setStyle("-fx-text-fill: #FCA5A5; -fx-font-size: 12px;");
        errorLabel.setWrapText(true);

        Button connectBtn = new Button("Connect to Host");
        connectBtn.setId("joinConnectButton");
        connectBtn.setDefaultButton(true);
        connectBtn.getStyleClass().add("button-primary");
        connectBtn.setMaxWidth(Double.MAX_VALUE);

        Runnable doConnect = () -> {
            String host = hostField.getText() == null ? "" : hostField.getText().trim();
            String hostError = AppConfigService.validateJoinHost(host);
            if (hostError != null) {
                errorLabel.setText(hostError);
                return;
            }
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (RuntimeException invalidPort) {
                errorLabel.setText("Enter a valid TCP port between 1 and 65535.");
                return;
            }
            activeConfig = activeConfig.withEndpoint(activeConfig.getStartupMode(), host, port);
            startJoinWorkflow(host, port);
        };
        connectBtn.setOnAction(e -> doConnect.run());
        hostField.setOnAction(e -> doConnect.run());
        portField.setOnAction(e -> doConnect.run());

        Button backBtn = new Button("← Back");
        backBtn.getStyleClass().add("button-outline");
        backBtn.setOnAction(e -> showWelcomeSelector());

        Button settingsBtn = new Button("Startup Settings");
        settingsBtn.getStyleClass().add("button-outline");
        settingsBtn.setOnAction(e -> openStartupSettingsDialog(false));

        HBox bottomBar = new HBox(10, backBtn, new Region(), settingsBtn);
        HBox.setHgrow(bottomBar.getChildren().get(1), Priority.ALWAYS);

        panel.getChildren().addAll(
                eyebrow, title, hint,
                new VBox(6, hostLbl, hostField),
                new VBox(6, portLbl, portField),
                errorLabel, connectBtn, bottomBar
        );
        scene.setRoot(wrapOnDarkCanvas(panel));
    }

    private void startHostWorkflow(AppConfig config) {
        stopActiveNetworkResources();
        activeRuntimeMode = StartupMode.HOST;
        int targetPort = config.getServerPort();
        showStartupProgressView("Starting embedded authoritative server on TCP port " + targetPort + "…");

        Thread starter = new Thread(() -> {
            try {
                Path dataDir = resolveHostDataDirectory(config);
                SocketServer server = ServerMain.createSocketServer(targetPort, dataDir);
                int boundPort = server.startAsync().join();
                this.embeddedServer = server;
                Platform.runLater(() -> connectClientToEndpoint(
                        "127.0.0.1",
                        boundPort,
                        StartupMode.HOST,
                        () -> startHostWorkflow(activeConfig)
                ));
            } catch (Exception failure) {
                Platform.runLater(() -> showConnectionFailureView(
                        StartupMode.HOST,
                        "Could not start Host server on TCP/" + targetPort,
                        UiUtils.rootMessage(failure)
                                + "\n\nDiagnostics:\n"
                                + "• Close any other Host instance or standalone ServerMain using port " + targetPort + ".\n"
                                + "• Allow inbound TCP/" + targetPort + " in Windows Defender Firewall so teammates can join.\n"
                                + "• Or change server.port in Startup Settings.",
                        () -> startHostWorkflow(activeConfig)
                ));
            }
        }, "auction-host-startup");
        starter.setDaemon(true);
        starter.start();
    }

    private void startJoinWorkflow(String host, int port) {
        // Crucial rule: Join mode NEVER starts a local server or uses local independent storage.
        stopActiveNetworkResources();
        activeRuntimeMode = StartupMode.JOIN;
        showStartupProgressView("Connecting to Host server at " + host + ":" + port + "…");
        connectClientToEndpoint(host, port, StartupMode.JOIN, () -> startJoinWorkflow(host, port));
    }

    private void connectClientToEndpoint(String host, int port, StartupMode runtimeMode, Runnable retryAction) {
        AuctionApiClient candidateApi = new AuctionApiClient(host, port, this::handleServerEvent);
        this.api = candidateApi;
        candidateApi.connectAsync().whenComplete((ignored, error) -> Platform.runLater(() -> {
            if (error != null) {
                candidateApi.close();
                if (this.api == candidateApi) {
                    this.api = null;
                }
                showConnectionFailureView(
                        runtimeMode,
                        "Unable to connect to " + host + ":" + port,
                        UiUtils.rootMessage(error)
                                + "\n\nNetwork & Firewall Diagnostics:\n"
                                + "• Confirm the Host computer has started the server in Host mode.\n"
                                + "• Verify both computers are online in the same LAN or Radmin VPN network.\n"
                                + "• Verify the Host's Windows Firewall permits inbound TCP port " + port + ".\n"
                                + "• Do not use 127.0.0.1 from a remote PC or 0.0.0.0 as a destination address.",
                        retryAction
                );
                return;
            }

            ClientContext context = new ClientContext(
                    this, candidateApi, new SessionManager(), configService, activeConfig);
            ClientContext.install(context);
            candidateApi.subscribeConnectionState(isConnected -> Platform.runLater(() -> {
                if (mainController != null) {
                    mainController.updateConnectionState(isConnected);
                }
            }));
            showLogin();
        }));
    }

    private void showStartupProgressView(String message) {
        VBox panel = new VBox(16);
        panel.setId("startupProgressView");
        panel.getStyleClass().add("startup-shell");
        panel.setAlignment(Pos.CENTER);
        panel.setMaxWidth(460);

        Label brand = new Label("AURELIA");
        brand.getStyleClass().add("eyebrow-light");
        ProgressIndicator spinner = new ProgressIndicator();
        Label status = new Label(message);
        status.getStyleClass().add("startup-copy-light");
        status.setWrapText(true);
        panel.getChildren().addAll(brand, spinner, status);
        scene.setRoot(wrapOnDarkCanvas(panel));
    }

    private void showConnectionFailureView(StartupMode failedMode, String heading,
                                           String diagnosticDetail, Runnable retryAction) {
        VBox panel = new VBox(18);
        panel.setId("connectionFailureView");
        panel.getStyleClass().add("startup-shell");
        panel.setMaxWidth(600);

        Label eyebrow = new Label(failedMode == StartupMode.HOST ? "HOST STARTUP DIAGNOSTIC" : "JOIN CONNECTION DIAGNOSTIC");
        eyebrow.getStyleClass().add("eyebrow-light");
        Label title = new Label(heading);
        title.getStyleClass().add("startup-title-light");
        title.setStyle("-fx-font-size: 22px;");

        VBox errBox = new VBox(8);
        errBox.getStyleClass().add("startup-error-box");
        Label errTitle = new Label("No local fallback server was created (authoritative data integrity protected)");
        errTitle.getStyleClass().add("startup-error-title");
        errTitle.setWrapText(true);
        Label errBody = new Label(diagnosticDetail);
        errBody.setId("connectionDiagnosticText");
        errBody.getStyleClass().add("startup-error-copy");
        errBody.setWrapText(true);
        errBox.getChildren().addAll(errTitle, errBody);

        Button retryBtn = new Button("↻  Retry");
        retryBtn.setId("retryConnectionButton");
        retryBtn.getStyleClass().add("button-primary");
        retryBtn.setOnAction(e -> retryAction.run());

        Button settingsBtn = new Button("⚙  Connection Settings");
        settingsBtn.setId("failureSettingsButton");
        settingsBtn.getStyleClass().add("button-outline");
        settingsBtn.setOnAction(e -> openStartupSettingsDialog(true));

        Button selectModeBtn = new Button("Switch Mode (Host / Join)");
        selectModeBtn.setId("switchModeButton");
        selectModeBtn.getStyleClass().add("button-outline");
        selectModeBtn.setOnAction(e -> showWelcomeSelector());

        HBox actions = new HBox(10, retryBtn, settingsBtn, selectModeBtn);
        actions.setAlignment(Pos.CENTER_LEFT);
        panel.getChildren().addAll(eyebrow, title, errBox, actions);
        scene.setRoot(wrapOnDarkCanvas(panel));
    }

    public void openStartupSettingsDialog(boolean applyImmediatelyOnSave) {
        StartupSettingsDialog.show(stage, configService, activeConfig).ifPresent(saved -> {
            this.activeConfig = saved;
            if (ClientContext.isInitialized()) {
                ClientContext.get().updateConfig(saved);
            }
            if (applyImmediatelyOnSave) {
                executeConfiguredStartup(saved);
            }
        });
    }

    private Path resolveHostDataDirectory(AppConfig config) throws IOException {
        if (!config.getServerDataDir().isBlank()) {
            return Path.of(config.getServerDataDir());
        }
        return ServerMain.resolveDefaultHostDataDir();
    }

    private static StackPane wrapOnDarkCanvas(Region child) {
        StackPane root = new StackPane(child);
        root.setPadding(new Insets(32));
        root.getStyleClass().add("startup-root");
        return root;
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
        if (mainController != null) {
            mainController.refreshIdentity();
        }
    }

    public void showMain() {
        try {
            FXMLLoader loader = new FXMLLoader(AuctionApp.class.getResource(
                    "/com/auction/client/views/main-view.fxml"));
            Parent root = loader.load();
            mainController = loader.getController();
            ClientContext.get().navigation().attach(mainController);
            scene.setRoot(root);
            mainController.showPage("dashboard");
        } catch (IOException exception) {
            showFatalError(exception);
        }
    }

    public StartupMode getActiveRuntimeMode() {
        return activeRuntimeMode;
    }

    public boolean isEmbeddedHostActive() {
        return embeddedServer != null && embeddedServer.isRunning();
    }

    public Scene getPrimaryScene() {
        return scene;
    }

    private Parent loadView(String file) throws IOException {
        FXMLLoader loader = new FXMLLoader(AuctionApp.class.getResource(
                "/com/auction/client/views/" + file));
        return loader.load();
    }

    private void addStylesheet(Scene targetScene) {
        targetScene.getStylesheets().add(AuctionApp.class.getResource(
                "/com/auction/client/css/app.css").toExternalForm());
    }

    private void loadWindowIcon(Stage targetStage) {
        try (InputStream iconStream = AuctionApp.class.getResourceAsStream(
                "/com/auction/client/icons/aurelia-icon.png")) {
            if (iconStream != null) {
                targetStage.getIcons().add(new Image(iconStream));
            }
        } catch (IOException ignored) {
        }
    }

    private void handleServerEvent(Response response) {
        if (response == null || response.getEventType() == null) {
            return;
        }
        Platform.runLater(() -> {
            if (mainController != null) {
                mainController.onServerBroadcast(response);
            }
        });
    }

    private void showFatalError(Exception exception) {
        System.err.println("Could not load the JavaFX view: " + exception.getMessage());
        Platform.exit();
    }

    private void stopActiveNetworkResources() {
        if (api != null) {
            api.close();
            api = null;
        }
        if (embeddedServer != null) {
            embeddedServer.close();
            embeddedServer = null;
        }
    }

    public void shutdown() {
        stopActiveNetworkResources();
    }

    @Override
    public void stop() {
        shutdown();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
