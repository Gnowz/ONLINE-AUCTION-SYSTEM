package com.auction.client;

import com.auction.client.app.AuctionApp;
import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionCardFactory;
import com.auction.client.component.AuctionData;
import com.auction.client.component.AuctionDetailPane;
import com.auction.client.config.AppConfig;
import com.auction.client.config.AppConfigService;
import com.auction.client.config.StartupMode;
import com.auction.client.controller.MainController;
import com.auction.client.controller.SellerController;
import com.auction.client.network.AuctionApiClient;
import com.auction.client.network.SocketClient;
import com.auction.client.session.SessionManager;
import com.auction.client.util.UiUtils;
import com.auction.server.ServerMain;
import com.auction.server.network.SocketServer;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class JavaFxClientUiTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void startJavaFxToolkit() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
            assertTrue(latch.await(10, TimeUnit.SECONDS), "JavaFX toolkit failed to start.");
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already running in current JVM.
        }
        Platform.setImplicitExit(false);
    }

    @Test
    void appConfigVietnamTimeAndHeartbeatTimeoutBehaveDeterministically() throws Exception {
        Path propFile = tempDir.resolve("auction.properties");
        AppConfigService service = new AppConfigService(propFile);
        int freePort = findFreePort();
        AppConfig saved = new AppConfig(StartupMode.JOIN, "192.168.1.50", freePort, "", UiUtils.VIETNAM_ZONE);
        service.save(saved);
        assertEquals(saved, service.load());
        assertNotNull(AppConfigService.validateJoinHost("0.0.0.0"));
        assertNotNull(AppConfigService.validateJoinHost(""));
        assertNull(AppConfigService.validateJoinHost("26.188.205.214"));

        Instant converted = UiUtils.localVietnamToUtc(
                LocalDate.of(2026, 12, 20), LocalTime.of(20, 30), UiUtils.VIETNAM_ZONE);
        assertEquals(Instant.parse("2026-12-20T13:30:00Z"), converted);

        DatePicker picker = onFx(() -> SellerController.datePicker(LocalDate.of(2026, 12, 20)));
        assertEquals("20/12/2026", onFx(() -> picker.getConverter().toString(picker.getValue())));
        assertEquals(LocalDate.of(2026, 12, 25), onFx(() -> picker.getConverter().fromString("25/12/2026")));

        Boolean toggleWorked = onFx(() -> {
            PasswordField pf = new PasswordField();
            pf.setText("SecretPass99");
            HBox wrapped = UiUtils.wrapPasswordWithToggle(pf);
            return wrapped.getChildren().size() == 2 && "SecretPass99".equals(pf.getText());
        });
        assertTrue(toggleWorked);

        CountDownLatch disconnected = new CountDownLatch(1);
        try (ServerSocket blackhole = new ServerSocket(0)) {
            Socket accepted = null;
            try (SocketClient client = new SocketClient(
                    "127.0.0.1", blackhole.getLocalPort(), null,
                    disconnected::countDown, 1_000, 350L, 300L)) {
                client.connect();
                accepted = blackhole.accept();
                assertTrue(disconnected.await(3, TimeUnit.SECONDS),
                        "Client heartbeat must detect an unresponsive server and close cleanly.");
                assertFalse(client.isConnected());
            } finally {
                if (accepted != null) accepted.close();
            }
        }
    }

    @Test
    void startupModesAutoHostAutoJoinAndFailedJoinDiagnosticWorkWithoutSilentFallback() throws Exception {
        int closedPort = findFreePort();
        Path failCfgPath = tempDir.resolve("fail-join.properties");
        System.setProperty(AppConfigService.PROP_CONFIG_PATH, failCfgPath.toString());
        new AppConfigService(failCfgPath).save(
                new AppConfig(StartupMode.JOIN, "127.0.0.1", closedPort, "", UiUtils.VIETNAM_ZONE));

        AuctionApp app = onFx(AuctionApp::new);
        Stage stage = onFx(Stage::new);
        try {
            runOnFx(() -> app.start(stage));
            waitForSceneNode(app, "#connectionFailureView", 6_000);
            assertFalse(app.isEmbeddedHostActive(),
                    "Failed JOIN must NEVER start an embedded local server.");

            try (SocketServer externalHost = ServerMain.createSocketServer(0, tempDir.resolve("host-data"))) {
                int hostPort = externalHost.startAsync().get(5, TimeUnit.SECONDS);
                AppConfig joinOk = new AppConfig(StartupMode.JOIN, "127.0.0.1", hostPort, "", UiUtils.VIETNAM_ZONE);
                runOnFx(() -> app.executeConfiguredStartup(joinOk));
                waitForSceneNode(app, "#loginRoot", 6_000);
                assertFalse(app.isEmbeddedHostActive(), "JOIN client must not run an embedded server.");
            }

            int autoHostPort = findFreePort();
            AppConfig hostOk = new AppConfig(
                    StartupMode.HOST, "", autoHostPort, tempDir.resolve("embedded-data").toString(), UiUtils.VIETNAM_ZONE);
            runOnFx(() -> app.executeConfiguredStartup(hostOk));
            waitForSceneNode(app, "#loginRoot", 6_000);
            assertTrue(app.isEmbeddedHostActive(), "HOST mode must start the embedded authoritative server.");
        } finally {
            runOnFx(() -> {
                app.shutdown();
                stage.close();
            });
            System.clearProperty(AppConfigService.PROP_CONFIG_PATH);
        }
    }

    @Test
    void auctionDetailPaneKeepsBottomControlsVisibleWithLargeHistorySupportsEnterKeyAutoBidAntiSnipingAndRoleGuards() throws Exception {
        try (SocketServer server = ServerMain.createSocketServer(0, tempDir.resolve("ui-auction-data"))) {
            int port = server.startAsync().get(5, TimeUnit.SECONDS);

            try (AuctionApiClient sellerApi = new AuctionApiClient("127.0.0.1", port, null);
                 AuctionApiClient bidder1Api = new AuctionApiClient("127.0.0.1", port, null);
                 AuctionApiClient bidder2Api = new AuctionApiClient("127.0.0.1", port, null)) {

                sellerApi.connectAsync().get(5, TimeUnit.SECONDS);
                bidder1Api.connectAsync().get(5, TimeUnit.SECONDS);
                bidder2Api.connectAsync().get(5, TimeUnit.SECONDS);

                assertTrue(sellerApi.send("REGISTER", json("username", "uiseller", "password", "Password123",
                        "email", "uis@example.com", "role", "SELLER", "shopName", "Gallery")).get().isSuccess());
                assertTrue(sellerApi.send("LOGIN", json("username", "uiseller", "password", "Password123")).get().isSuccess());

                assertTrue(bidder1Api.send("REGISTER", json("username", "uibidder1", "password", "Password123",
                        "email", "uib1@example.com", "role", "BIDDER")).get().isSuccess());
                var b1Login = bidder1Api.send("LOGIN", json("username", "uibidder1", "password", "Password123")).get();
                assertTrue(b1Login.isSuccess());

                assertTrue(bidder2Api.send("REGISTER", json("username", "uibidder2", "password", "Password123",
                        "email", "uib2@example.com", "role", "BIDDER")).get().isSuccess());
                assertTrue(bidder2Api.send("LOGIN", json("username", "uibidder2", "password", "Password123")).get().isSuccess());

                var prod = sellerApi.send("CREATE_PRODUCT", json(
                        "type", "ART", "name", "Lacquer Painting", "description", "Museum grade lacquer",
                        "startingPrice", "1000000", "artist", "Nguyen Gia", "creationYear", 2022)).get();
                assertTrue(prod.isSuccess());

                Instant now = Instant.now();
                var auc = sellerApi.send("CREATE_AUCTION", json(
                        "itemId", prod.getData().get("itemId").getAsString(),
                        "startTime", now.plusMillis(150).toString(),
                        "endTime", now.plusSeconds(22).toString(),
                        "minBidStep", "10000")).get();
                assertTrue(auc.isSuccess(), auc.getMessage());
                String auctionId = auc.getData().get("auctionId").getAsString();
                Thread.sleep(300);

                long currentAmount = 1_000_000L;
                for (int i = 0; i < 120; i++) {
                    AuctionApiClient who = (i % 2 == 0) ? bidder1Api : bidder2Api;
                    var bResp = who.send("PLACE_BID", json(
                            "auctionId", auctionId, "amount", String.valueOf(currentAmount))).get();
                    assertTrue(bResp.isSuccess(), bResp.getMessage());
                    currentAmount += 10_000L;
                }

                AuctionApp dummyApp = onFx(AuctionApp::new);
                SessionManager session = new SessionManager();
                session.startSession(b1Login.getData());
                ClientContext.install(new ClientContext(dummyApp, bidder1Api, session));

                // Verify MainController FXML & strict role guard for BIDDER (Admin & Seller nav hidden)
                Boolean roleGuarded = onFx(() -> {
                    try {
                        FXMLLoader loader = new FXMLLoader(AuctionApp.class.getResource(
                                "/com/auction/client/views/main-view.fxml"));
                        Parent mainRoot = loader.load();
                        MainController mc = loader.getController();
                        ClientContext.get().navigation().attach(mc);
                        Button adminBtn = (Button) mainRoot.lookup("#adminNav");
                        Button sellerBtn = (Button) mainRoot.lookup("#sellerNav");
                        return adminBtn != null && !adminBtn.isVisible()
                                && sellerBtn != null && !sellerBtn.isVisible();
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                });
                assertTrue(roleGuarded, "BIDDER session must never see Seller or Admin navigation controls.");

                var auctionsResp = bidder1Api.send("GET_AUCTIONS", new JsonObject()).get();
                var productsResp = bidder1Api.send("GET_PRODUCTS", new JsonObject()).get();
                AuctionData.Entry entry = AuctionData.merge(auctionsResp, productsResp).get(0);

                Node card = onFx(() -> AuctionCardFactory.create(entry, ignored -> {}));
                assertNotNull(card);

                Stage detailStage = onFx(Stage::new);
                AuctionDetailPane detailPane = onFx(() -> {
                    AuctionDetailPane pane = new AuctionDetailPane(entry, null);
                    Scene sc = new Scene(pane, 840, 660);
                    sc.getStylesheets().add(AuctionApp.class.getResource("/com/auction/client/css/app.css").toExternalForm());
                    detailStage.setScene(sc);
                    detailStage.show();
                    pane.applyCss();
                    pane.layout();
                    return pane;
                });

                try {
                    long deadline = System.currentTimeMillis() + 5_000;
                    while (onFx(() -> detailPane.getHistoryListView().getItems().size()) < 120
                            && System.currentTimeMillis() < deadline) {
                        Thread.sleep(60);
                    }
                    assertEquals(120, onFx(() -> detailPane.getHistoryListView().getItems().size()));

                    Bounds bottomBounds = onFx(() -> {
                        detailPane.applyCss();
                        detailPane.layout();
                        return detailPane.getBottomContainer().getBoundsInParent();
                    });
                    assertTrue(bottomBounds.getHeight() > 80);
                    assertTrue(bottomBounds.getMaxY() <= 665.0,
                            "Bottom bidding panel must stay visible inside viewport (maxY=" + bottomBounds.getMaxY() + ")");
                    assertTrue(onFx(() -> detailPane.getPlaceBidButton().isVisible() && !detailPane.getPlaceBidButton().isDisabled()));

                    String nextBidStr = String.valueOf(currentAmount + 10_000L);
                    runOnFx(() -> {
                        detailPane.getBidAmountField().setText(nextBidStr);
                        detailPane.getBidAmountField().fireEvent(new ActionEvent());
                        detailPane.getPlaceBidButton().fire();
                    });

                    deadline = System.currentTimeMillis() + 5_000;
                    while (onFx(() -> detailPane.getHistoryListView().getItems().size()) < 121
                            && System.currentTimeMillis() < deadline) {
                        Thread.sleep(60);
                    }
                    assertEquals(121, onFx(() -> detailPane.getHistoryListView().getItems().size()));
                    assertTrue(onFx(detailStage::isShowing));
                    assertTrue(onFx(() -> detailPane.getAntiSnipingBanner().isVisible()));

                    String autoCeiling = String.valueOf(currentAmount + 500_000L);
                    runOnFx(() -> {
                        detailPane.getAutoBidMaxField().setText(autoCeiling);
                        detailPane.getAutoBidMaxField().fireEvent(new ActionEvent());
                    });
                    deadline = System.currentTimeMillis() + 5_000;
                    while (onFx(() -> detailPane.getCancelAutoBidButton().isDisabled())
                            && System.currentTimeMillis() < deadline) {
                        Thread.sleep(60);
                    }
                    assertFalse(onFx(() -> detailPane.getCancelAutoBidButton().isDisabled()));

                    runOnFx(() -> detailPane.getCancelAutoBidButton().fire());
                    deadline = System.currentTimeMillis() + 5_000;
                    while (!onFx(() -> detailPane.getCancelAutoBidButton().isDisabled())
                            && System.currentTimeMillis() < deadline) {
                        Thread.sleep(60);
                    }
                    assertTrue(onFx(() -> detailPane.getCancelAutoBidButton().isDisabled()));
                } finally {
                    runOnFx(() -> {
                        detailPane.close();
                        detailStage.close();
                    });
                }
            }
        }
    }

    private static void waitForSceneNode(AuctionApp app, String selector, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            Boolean found = onFx(() -> app.getPrimaryScene() != null
                    && app.getPrimaryScene().getRoot() != null
                    && app.getPrimaryScene().getRoot().lookup(selector) != null);
            if (Boolean.TRUE.equals(found)) {
                return;
            }
            Thread.sleep(75);
        }
        fail("Timed out waiting for JavaFX node selector: " + selector);
    }

    private static <T> T onFx(Supplier<T> action) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return action.get();
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future.get(10, TimeUnit.SECONDS);
    }

    private static void runOnFx(Runnable action) throws Exception {
        onFx(() -> {
            action.run();
            return null;
        });
    }

    private static int findFreePort() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            return ss.getLocalPort();
        }
    }

    private static JsonObject json(Object... kv) {
        JsonObject obj = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] instanceof Number n) obj.addProperty((String) kv[i], n);
            else obj.addProperty((String) kv[i], kv[i + 1].toString());
        }
        return obj;
    }
}
