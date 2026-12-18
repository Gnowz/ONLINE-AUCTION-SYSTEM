package com.auction.client.component;

import com.auction.client.config.AppConfig;
import com.auction.client.config.AppConfigService;
import com.auction.client.config.StartupMode;
import com.auction.client.util.UiUtils;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.io.IOException;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Dialog for viewing, testing, and saving per-machine {@code auction.properties} settings
 * (Startup Mode: SELECT / HOST / JOIN, Host IP, Port, Data Directory, and Display Timezone).
 */
public final class StartupSettingsDialog {
    private StartupSettingsDialog() {
    }

    public static Optional<AppConfig> show(Window owner, AppConfigService configService, AppConfig current) {
        Dialog<AppConfig> dialog = new Dialog<>();
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Startup & Server Configuration");
        dialog.setHeaderText(null);
        UiUtils.styleDialog(dialog.getDialogPane());

        ButtonType saveType = new ButtonType("Save configuration", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveType, ButtonType.CANCEL);

        Label heading = new Label("Startup & Connection Preferences");
        heading.getStyleClass().add("section-heading");
        Label sub = new Label("Saved to: " + configService.getConfigPath());
        sub.getStyleClass().add("mono-text");
        sub.setWrapText(true);

        ComboBox<StartupMode> modeBox = new ComboBox<>();
        modeBox.getItems().setAll(StartupMode.SELECT, StartupMode.HOST, StartupMode.JOIN);
        modeBox.setValue(current.getStartupMode());
        modeBox.setMaxWidth(Double.MAX_VALUE);

        TextField hostField = new TextField(current.getServerHost());
        hostField.setPromptText("Host LAN or Radmin VPN IPv4 (required for JOIN)");
        hostField.getStyleClass().add("text-input");

        TextField portField = new TextField(String.valueOf(current.getServerPort()));
        portField.setPromptText("5000");
        portField.getStyleClass().add("text-input");

        TextField dataDirField = new TextField(current.getServerDataDir());
        dataDirField.setPromptText("Default (%LOCALAPPDATA%\\OnlineAuctionSystem\\data or ./data)");
        dataDirField.getStyleClass().add("text-input");

        ComboBox<String> zoneBox = new ComboBox<>();
        zoneBox.getItems().addAll("Asia/Ho_Chi_Minh", "UTC", "Asia/Singapore", "Asia/Tokyo", "Europe/London");
        zoneBox.setEditable(true);
        zoneBox.setValue(current.getTimezone().getId());
        zoneBox.setMaxWidth(Double.MAX_VALUE);

        Label reachabilityLabel = new Label(" ");
        reachabilityLabel.getStyleClass().add("muted-small");
        reachabilityLabel.setWrapText(true);

        Button probeBtn = new Button("Test Host Reachability");
        probeBtn.getStyleClass().add("button-outline");
        probeBtn.setOnAction(event -> {
            String host = hostField.getText() == null ? "" : hostField.getText().trim();
            String err = AppConfigService.validateJoinHost(host);
            if (err != null) {
                reachabilityLabel.setText(err);
                return;
            }
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (RuntimeException ex) {
                reachabilityLabel.setText("Enter a valid TCP port (1–65535).");
                return;
            }
            probeBtn.setDisable(true);
            reachabilityLabel.setText("Probing TCP " + host + ":" + port + "…");
            CompletableFuture.supplyAsync(() -> AppConfigService.isTcpReachable(host, port, 2_000))
                    .whenComplete((ok, ex) -> Platform.runLater(() -> {
                        probeBtn.setDisable(false);
                        if (Boolean.TRUE.equals(ok)) {
                            reachabilityLabel.setText("Reachable: TCP endpoint " + host + ":" + port + " accepted connection.");
                        } else {
                            reachabilityLabel.setText("Unreachable: Ensure Host server is running, Radmin VPN/LAN is online, and Windows Firewall allows inbound TCP/" + port + ".");
                        }
                    }));
        });

        Label statusLabel = new Label("");
        statusLabel.getStyleClass().add("form-status");
        statusLabel.setWrapText(true);

        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(12);
        addRow(grid, 0, "Startup mode", modeBox);
        addRow(grid, 1, "Remote Host IP (JOIN)", hostField);
        addRow(grid, 2, "TCP Port", portField);
        addRow(grid, 3, "Host Data Directory", dataDirField);
        addRow(grid, 4, "Display Timezone", zoneBox);

        Runnable syncFields = () -> {
            StartupMode selected = modeBox.getValue();
            dataDirField.setDisable(selected == StartupMode.JOIN);
        };
        modeBox.setOnAction(e -> syncFields.run());
        syncFields.run();

        HBox probeBar = new HBox(10, probeBtn, reachabilityLabel);
        probeBar.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(14, heading, sub, grid, probeBar, statusLabel);
        content.setPadding(new Insets(8));
        content.setPrefWidth(560);
        dialog.getDialogPane().setContent(content);

        final AppConfig[] validatedResult = new AppConfig[1];
        Node saveBtn = dialog.getDialogPane().lookupButton(saveType);
        saveBtn.addEventFilter(ActionEvent.ACTION, event -> {
            StartupMode mode = modeBox.getValue() == null ? StartupMode.SELECT : modeBox.getValue();
            String host = hostField.getText() == null ? "" : hostField.getText().trim();
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (RuntimeException ex) {
                statusLabel.setText("TCP port must be a whole number between 1 and 65535.");
                event.consume();
                return;
            }
            if (mode == StartupMode.JOIN) {
                String hostErr = AppConfigService.validateJoinHost(host);
                if (hostErr != null) {
                    statusLabel.setText(hostErr);
                    event.consume();
                    return;
                }
            }
            ZoneId zone;
            try {
                String rawZone = zoneBox.getEditor() != null && !zoneBox.getEditor().getText().isBlank()
                        ? zoneBox.getEditor().getText().trim()
                        : zoneBox.getValue();
                zone = ZoneId.of(rawZone);
            } catch (RuntimeException ex) {
                statusLabel.setText("Enter a valid IANA timezone, e.g. Asia/Ho_Chi_Minh.");
                event.consume();
                return;
            }

            AppConfig updated = new AppConfig(mode, host, port, dataDirField.getText(), zone);
            try {
                configService.save(updated);
                validatedResult[0] = updated;
            } catch (IOException | RuntimeException saveError) {
                statusLabel.setText("Could not save configuration: " + saveError.getMessage());
                event.consume();
            }
        });

        dialog.setResultConverter(btn -> btn == saveType ? validatedResult[0] : null);
        return dialog.showAndWait();
    }

    private static void addRow(GridPane grid, int row, String caption, Node control) {
        Label label = new Label(caption);
        label.getStyleClass().add("field-label");
        label.setMinWidth(155);
        grid.add(label, 0, row);
        grid.add(control, 1, row);
        GridPane.setHgrow(control, Priority.ALWAYS);
    }
}
