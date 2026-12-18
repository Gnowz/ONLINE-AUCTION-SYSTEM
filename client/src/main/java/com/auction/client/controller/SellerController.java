package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionCardFactory;
import com.auction.client.component.AuctionData;
import com.auction.client.component.AuctionDetailDialog;
import com.auction.client.util.ImageCache;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class SellerController implements RefreshableView {
    @FXML private Label productCount;
    @FXML private Label listedCount;
    @FXML private Label availableCount;
    @FXML private Label liveSellerCount;
    @FXML private VBox productList;
    @FXML private VBox sellerAuctionList;

    private List<JsonObject> ownedProducts = new ArrayList<>();
    private List<JsonObject> ownedAuctions = new ArrayList<>();
    private Map<String, JsonObject> productsById = new HashMap<>();
    private Set<String> auctionProductIds = new HashSet<>();

    @FXML
    private void initialize() {
        loadData();
    }

    @Override
    public void onRealtimeEvent(Response event) {
        loadData();
    }

    @FXML
    private void refresh() {
        loadData();
    }

    private void loadData() {
        var productsFuture = ClientContext.get().api().send("GET_PRODUCTS", new JsonObject());
        var auctionsFuture = ClientContext.get().api().send("GET_AUCTIONS", new JsonObject());

        productsFuture.thenCombine(auctionsFuture, (productsResponse, auctionsResponse) -> {
            if (!productsResponse.isSuccess()) throw new IllegalStateException(productsResponse.getMessage());
            if (!auctionsResponse.isSuccess()) throw new IllegalStateException(auctionsResponse.getMessage());

            JsonArray products = AuctionData.array(productsResponse.getData(), "products");
            JsonArray auctions = AuctionData.array(auctionsResponse.getData(), "auctions");

            List<JsonObject> ownedItems = new ArrayList<>();
            Map<String, JsonObject> itemMap = new HashMap<>();
            List<JsonObject> myAuctions = new ArrayList<>();
            Set<String> listedIds = new HashSet<>();
            String sellerId = ClientContext.get().session().getUserId();

            for (int i = 0; i < products.size(); i++) {
                JsonObject item = products.get(i).getAsJsonObject();
                itemMap.put(AuctionData.value(item, "itemId"), item);
                if (sellerId.equals(AuctionData.value(item, "sellerId"))) {
                    ownedItems.add(item);
                }
            }
            for (int i = 0; i < auctions.size(); i++) {
                JsonObject auction = auctions.get(i).getAsJsonObject();
                if (sellerId.equals(AuctionData.value(auction, "sellerId"))) {
                    listedIds.add(AuctionData.value(auction, "itemId"));
                    myAuctions.add(auction);
                }
            }
            myAuctions.sort(Comparator.comparing((JsonObject a) -> AuctionData.value(a, "startTime")).reversed());
            return new SellerSnapshot(ownedItems, myAuctions, itemMap, listedIds);
        }).whenComplete((snapshot, error) -> Platform.runLater(() -> {
            if (error != null) {
                productList.getChildren().setAll(UiUtils.emptyState("Inventory unavailable", UiUtils.rootMessage(error)));
                sellerAuctionList.getChildren().setAll(UiUtils.emptyState("Auctions unavailable", UiUtils.rootMessage(error)));
                productCount.setText("—");
                listedCount.setText("—");
                availableCount.setText("—");
                liveSellerCount.setText("—");
                return;
            }
            ownedProducts = snapshot.products();
            ownedAuctions = snapshot.auctions();
            productsById = snapshot.productsById();
            auctionProductIds = snapshot.auctionProductIds();

            long listed = ownedProducts.stream()
                    .filter(item -> auctionProductIds.contains(AuctionData.value(item, "itemId")))
                    .count();
            long running = ownedAuctions.stream()
                    .filter(a -> "RUNNING".equals(AuctionData.value(a, "status")))
                    .count();

            productCount.setText(String.valueOf(ownedProducts.size()));
            listedCount.setText(String.valueOf(listed));
            availableCount.setText(String.valueOf(Math.max(0L, ownedProducts.size() - listed)));
            liveSellerCount.setText(String.valueOf(running));

            renderProducts();
            renderSellerAuctions();
        }));
    }

    private void renderProducts() {
        if (ownedProducts.isEmpty()) {
            productList.getChildren().setAll(UiUtils.emptyState("Your catalog is empty",
                    "Click '＋ Add Product' above to register your first item with optional product photography."));
            return;
        }
        List<Node> rows = new ArrayList<>();
        for (JsonObject product : ownedProducts) {
            String itemId = AuctionData.value(product, "itemId");
            boolean listed = auctionProductIds.contains(itemId);

            VBox info = new VBox(3);
            Label name = new Label(AuctionData.value(product, "name"));
            name.getStyleClass().add("inventory-name");
            String descText = AuctionData.value(product, "descriptionText");
            Label meta = new Label(AuctionData.value(product, "type") + "  ·  Start "
                    + UiUtils.money(AuctionData.value(product, "startingPrice"))
                    + (descText.isBlank() ? "" : "  ·  " + descText));
            meta.getStyleClass().add("inventory-meta");
            meta.setWrapText(true);
            info.getChildren().addAll(name, meta);

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Label status = new Label(listed ? "LINKED TO AUCTION" : "READY TO SCHEDULE");
            status.getStyleClass().addAll("status-pill", listed ? "status-open" : "status-running");

            HBox actions = new HBox(8);
            actions.setAlignment(Pos.CENTER_RIGHT);
            if (!listed) {
                Button edit = new Button("Edit");
                edit.getStyleClass().add("button-outline");
                edit.setOnAction(event -> editProduct(product));

                Button delete = new Button("Delete");
                delete.getStyleClass().add("button-danger");
                delete.setOnAction(event -> deleteProduct(product));

                Button schedule = new Button("Schedule Auction →");
                schedule.getStyleClass().add("button-primary");
                schedule.setOnAction(event -> createAuction(product));
                actions.getChildren().addAll(edit, delete, schedule);
            }

            ImageView thumbnail = imageView(AuctionData.value(product, "imageData"), 72, 56);
            HBox row = new HBox(14, thumbnail, info, spacer, status, actions);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");
            rows.add(row);
        }
        productList.getChildren().setAll(rows);
    }

    private void renderSellerAuctions() {
        if (ownedAuctions.isEmpty()) {
            sellerAuctionList.getChildren().setAll(UiUtils.emptyState("No auctions scheduled yet",
                    "Schedule any unlisted catalog product above using Vietnam local time (dd/MM/yyyy HH:mm)."));
            return;
        }
        List<Node> rows = new ArrayList<>();
        for (JsonObject auction : ownedAuctions) {
            String itemId = AuctionData.value(auction, "itemId");
            JsonObject product = productsById.get(itemId);
            String productName = product != null ? AuctionData.value(product, "name") : "Product " + shortId(itemId);
            String status = AuctionData.value(auction, "status");
            int bids = UiUtils.integer(auction, "bidCount", 0);
            int extensions = UiUtils.integer(auction, "extensionCount", 0);

            VBox info = new VBox(3);
            HBox titleLine = new HBox(8);
            titleLine.setAlignment(Pos.CENTER_LEFT);
            Label name = new Label(productName);
            name.getStyleClass().add("inventory-name");
            Label pill = new Label(AuctionCardFactory.statusLabel(status));
            pill.getStyleClass().addAll("status-pill", AuctionCardFactory.statusClass(status));
            titleLine.getChildren().addAll(name, pill);
            if (extensions > 0) {
                Label ext = new Label("ANTI-SNIPING +" + extensions);
                ext.getStyleClass().add("badge-extended");
                titleLine.getChildren().add(ext);
            }

            Label meta = new Label("Current: " + UiUtils.money(AuctionData.value(auction, "currentPrice"))
                    + "  ·  " + bids + (bids == 1 ? " bid" : " bids")
                    + "  ·  " + UiUtils.date(AuctionData.value(auction, "startTime"))
                    + " → " + UiUtils.date(AuctionData.value(auction, "endTime")));
            meta.getStyleClass().add("inventory-meta");
            info.getChildren().addAll(titleLine, meta);

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Button inspectBtn = new Button("Inspect Lot →");
            inspectBtn.getStyleClass().add("button-outline");
            if (product != null) {
                inspectBtn.setOnAction(e -> AuctionDetailDialog.show(
                        new AuctionData.Entry(auction, product), ignored -> loadData()));
            } else {
                inspectBtn.setDisable(true);
            }

            HBox row = new HBox(12, info, spacer, inspectBtn);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");
            rows.add(row);
        }
        sellerAuctionList.getChildren().setAll(rows);
    }

    @FXML
    private void createProduct() {
        Dialog<ButtonType> dialog = productDialog(null, false);
        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get().getButtonData() != ButtonBar.ButtonData.OK_DONE) return;
        JsonObject data = (JsonObject) dialog.getDialogPane().getProperties().get("productPayload");
        if (data != null) {
            sendAction("CREATE_PRODUCT", data, "Product added to your catalog.");
        }
    }

    private void editProduct(JsonObject product) {
        Dialog<ButtonType> dialog = productDialog(product, true);
        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get().getButtonData() != ButtonBar.ButtonData.OK_DONE) return;
        JsonObject data = (JsonObject) dialog.getDialogPane().getProperties().get("productPayload");
        if (data != null) {
            sendAction("UPDATE_PRODUCT", data, "Product updated.");
        }
    }

    private Dialog<ButtonType> productDialog(JsonObject existing, boolean edit) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(edit ? "Edit Product" : "Add Product");
        dialog.setHeaderText(null);
        ButtonType save = new ButtonType(edit ? "Save Changes" : "Create Product", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button);
        UiUtils.styleDialog(dialog.getDialogPane());

        TextField name = field(existing == null ? "" : AuctionData.value(existing, "name"), "Product title");
        TextField description = field(existing == null ? "" : AuctionData.value(existing, "description"), "Detailed description");
        TextField price = field(existing == null ? "" : AuctionData.value(existing, "startingPrice"), "Starting price in VND");

        ComboBox<String> type = new ComboBox<>();
        type.getItems().setAll("ELECTRONICS", "ART", "VEHICLE");
        type.setMaxWidth(Double.MAX_VALUE);
        if (existing != null) {
            type.setValue(AuctionData.value(existing, "type"));
        } else {
            type.getSelectionModel().selectFirst();
        }
        if (edit) {
            type.setDisable(true);
        }

        TextField brand = field(existing == null ? "" : AuctionData.value(existing, "brand"), "Manufacturer / Brand");
        TextField warranty = field(existing == null ? "" : AuctionData.value(existing, "warrantyMonths"), "Warranty months (e.g. 12)");
        TextField artist = field(existing == null ? "" : AuctionData.value(existing, "artist"), "Artist / Creator");
        TextField creationYear = field(existing == null ? "" : AuctionData.value(existing, "creationYear"), "Creation year (e.g. 2024)");
        TextField manufactureYear = field(existing == null ? "" : AuctionData.value(existing, "manufactureYear"), "Manufacture year (e.g. 2023)");
        TextField mileage = field(existing == null ? "" : AuctionData.value(existing, "mileageKm"), "Mileage in km (e.g. 15000)");

        final String[] selectedImage = { existing == null ? "" : AuctionData.value(existing, "imageData") };
        ImageView preview = imageView(selectedImage[0], 160, 116);
        preview.setPreserveRatio(true);
        Button chooseImage = new Button("Choose Photo…");
        chooseImage.getStyleClass().add("button-outline");
        Button removeImage = new Button("Remove Photo");
        removeImage.getStyleClass().add("button-ghost");
        Label imageHint = new Label("PNG, JPG, or WebP · max 1 MB");
        imageHint.getStyleClass().add("muted-small");

        chooseImage.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose Product Image");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "Product images", "*.png", "*.jpg", "*.jpeg", "*.webp"));
            File file = chooser.showOpenDialog(dialog.getOwner());
            if (file == null) return;
            try {
                byte[] bytes = Files.readAllBytes(file.toPath());
                if (bytes.length > 1024 * 1024) {
                    UiUtils.alert(Alert.AlertType.WARNING, "Image too large", "Choose an image no larger than 1 MB.");
                    return;
                }
                selectedImage[0] = Base64.getEncoder().encodeToString(bytes);
                preview.setImage(new Image(new ByteArrayInputStream(bytes), 160, 116, true, true));
                imageHint.setText(file.getName());
            } catch (IOException ex) {
                UiUtils.alert(Alert.AlertType.ERROR, "Cannot read image", ex.getMessage());
            }
        });
        removeImage.setOnAction(event -> {
            selectedImage[0] = "";
            preview.setImage(null);
            imageHint.setText("No image selected");
        });

        VBox imagePanel = new VBox(8, new Label("Product Photography"), preview,
                new HBox(8, chooseImage, removeImage), imageHint);
        imagePanel.getStyleClass().add("image-picker-panel");

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(6));
        addRow(grid, 0, "Product Name", name);
        addRow(grid, 1, "Description", description);
        addRow(grid, 2, "Starting Price (VND)", price);
        addRow(grid, 3, "Category", type);
        addRow(grid, 4, "Brand", brand);
        addRow(grid, 5, "Warranty (months)", warranty);
        addRow(grid, 6, "Artist", artist);
        addRow(grid, 7, "Creation Year", creationYear);
        addRow(grid, 8, "Manufacture Year", manufactureYear);
        addRow(grid, 9, "Mileage (km)", mileage);

        Runnable updateCategoryFields = () -> {
            String selected = type.getValue();
            boolean electronics = "ELECTRONICS".equals(selected);
            boolean art = "ART".equals(selected);
            boolean vehicle = "VEHICLE".equals(selected);
            setRowVisible(grid, 4, electronics || vehicle);
            setRowVisible(grid, 5, electronics);
            setRowVisible(grid, 6, art);
            setRowVisible(grid, 7, art);
            setRowVisible(grid, 8, vehicle);
            setRowVisible(grid, 9, vehicle);
        };
        type.setOnAction(event -> updateCategoryFields.run());
        updateCategoryFields.run();

        Label heading = new Label(edit ? "Update Catalog Item" : "Register New Product");
        heading.getStyleClass().add("section-heading");
        VBox formContent = new VBox(14, heading, grid, imagePanel);
        formContent.setPadding(new Insets(6));

        ScrollPane scroll = new ScrollPane(formContent);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(510);
        scroll.getStyleClass().add("form-scroll");
        dialog.getDialogPane().setContent(scroll);
        dialog.getDialogPane().setPrefWidth(620);

        Node saveButton = dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            String selectedType = type.getValue();
            if (name.getText().isBlank() || description.getText().isBlank()) {
                UiUtils.alert(Alert.AlertType.WARNING, "Check details", "Name and description are required.");
                event.consume();
                return;
            }
            try {
                BigDecimal amount = UiUtils.parsePositiveMoney(price.getText());
                JsonObject payload = new JsonObject();
                payload.addProperty("name", name.getText().trim());
                payload.addProperty("description", description.getText().trim());
                payload.addProperty("startingPrice", amount.toPlainString());
                payload.addProperty("imageData", selectedImage[0]);
                payload.addProperty("type", selectedType);
                if (edit) {
                    payload.addProperty("itemId", AuctionData.value(existing, "itemId"));
                }
                switch (selectedType) {
                    case "ELECTRONICS" -> {
                        payload.addProperty("brand", brand.getText().trim());
                        payload.addProperty("warrantyMonths", Integer.parseInt(warranty.getText().trim()));
                    }
                    case "ART" -> {
                        payload.addProperty("artist", artist.getText().trim());
                        payload.addProperty("creationYear", Integer.parseInt(creationYear.getText().trim()));
                    }
                    case "VEHICLE" -> {
                        payload.addProperty("brand", brand.getText().trim());
                        payload.addProperty("manufactureYear", Integer.parseInt(manufactureYear.getText().trim()));
                        payload.addProperty("mileageKm", Integer.parseInt(mileage.getText().trim()));
                    }
                    default -> throw new IllegalArgumentException("Choose a product category.");
                }
                dialog.getDialogPane().getProperties().put("productPayload", payload);
            } catch (RuntimeException ex) {
                UiUtils.alert(Alert.AlertType.WARNING, "Check product details",
                        "Enter a positive starting price and valid category attributes.");
                event.consume();
            }
        });
        return dialog;
    }

    private void deleteProduct(JsonObject product) {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete '" + AuctionData.value(product, "name") + "' from your catalog? This cannot be undone.",
                ButtonType.CANCEL, ButtonType.OK);
        confirmation.setTitle("Delete Product");
        confirmation.setHeaderText(null);
        UiUtils.styleDialog(confirmation.getDialogPane());
        confirmation.showAndWait().ifPresent(button -> {
            if (button == ButtonType.OK) {
                JsonObject data = new JsonObject();
                data.addProperty("itemId", AuctionData.value(product, "itemId"));
                sendAction("DELETE_PRODUCT", data, "Product deleted.");
            }
        });
    }

    private void createAuction(JsonObject product) {
        final ZoneId displayZone = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDateTime defaultStart = LocalDateTime.now(displayZone)
                .plusMinutes(5).truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime defaultEnd = defaultStart.plusHours(24);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Schedule Auction");
        dialog.setHeaderText(null);
        ButtonType create = new ButtonType("Create Auction", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(create, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button);
        UiUtils.styleDialog(dialog.getDialogPane());

        Label heading = new Label("Schedule Auction · " + AuctionData.value(product, "name"));
        heading.getStyleClass().add("section-heading");

        DatePicker startDate = datePicker(defaultStart.toLocalDate());
        TextField startTime = timeField(defaultStart.toLocalTime());
        DatePicker endDate = datePicker(defaultEnd.toLocalDate());
        TextField endTime = timeField(defaultEnd.toLocalTime());

        Button startSoonChip = new Button("Start in 2 min");
        startSoonChip.getStyleClass().add("quick-chip");
        startSoonChip.setOnAction(e -> {
            LocalDateTime t = LocalDateTime.now(displayZone).plusMinutes(2).truncatedTo(ChronoUnit.MINUTES);
            startDate.setValue(t.toLocalDate());
            startTime.setText(t.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")));
        });

        Button dur1h = durationChip("+1h", startDate, startTime, endDate, endTime, 1);
        Button dur6h = durationChip("+6h", startDate, startTime, endDate, endTime, 6);
        Button dur24h = durationChip("+24h", startDate, startTime, endDate, endTime, 24);

        HBox startControls = new HBox(8, startDate, new Label("Time (HH:mm)"), startTime, startSoonChip);
        startControls.setAlignment(Pos.CENTER_LEFT);
        HBox endControls = new HBox(8, endDate, new Label("Time (HH:mm)"), endTime, dur1h, dur6h, dur24h);
        endControls.setAlignment(Pos.CENTER_LEFT);

        TextField step = field("100000", "Minimum bid increment in VND (e.g. 100,000)");
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.setPadding(new Insets(6));
        addRow(grid, 0, "Start (dd/MM/yyyy)", startControls);
        addRow(grid, 1, "End (dd/MM/yyyy)", endControls);
        addRow(grid, 2, "Minimum increment (VND)", step);

        Label timezoneNote = new Label(
                "Date format: dd/MM/yyyy · 24-hour time: HH:mm · Timezone: Asia/Ho_Chi_Minh (UTC+7). "
                + "Timestamps are converted automatically to authoritative UTC Instants for the server. "
                + "Anti-sniping automatically extends active auctions when valid bids arrive in the final 30 seconds.");
        timezoneNote.setWrapText(true);
        timezoneNote.getStyleClass().add("muted-small");

        VBox box = new VBox(12, heading, grid, timezoneNote);
        box.setPadding(new Insets(6));
        dialog.getDialogPane().setContent(box);
        dialog.getDialogPane().setPrefWidth(740);

        Node createButton = dialog.getDialogPane().lookupButton(create);
        createButton.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                if (startDate.getValue() == null || endDate.getValue() == null
                        || startTime.getText().isBlank() || endTime.getText().isBlank()) {
                    throw new IllegalArgumentException("Choose both start and end dates and enter 24h HH:mm times.");
                }
                Instant startInstant = UiUtils.localVietnamToUtc(
                        startDate.getValue(), UiUtils.parse24HourTime(startTime.getText()), displayZone);
                Instant endInstant = UiUtils.localVietnamToUtc(
                        endDate.getValue(), UiUtils.parse24HourTime(endTime.getText()), displayZone);

                String rawStep = step.getText() == null ? "0" : step.getText().trim().replace(",", "").replace(" ", "");
                BigDecimal minStep = new BigDecimal(rawStep);

                if (!startInstant.isAfter(Instant.now())) {
                    throw new IllegalArgumentException("Start date/time must be in the future.");
                }
                if (!endInstant.isAfter(startInstant)) {
                    throw new IllegalArgumentException("End date/time must be later than start date/time.");
                }
                if (minStep.signum() < 0) {
                    throw new IllegalArgumentException("Minimum bid increment cannot be negative.");
                }

                JsonObject payload = new JsonObject();
                payload.addProperty("itemId", AuctionData.value(product, "itemId"));
                payload.addProperty("startTime", startInstant.toString());
                payload.addProperty("endTime", endInstant.toString());
                payload.addProperty("minBidStep", minStep.toPlainString());
                dialog.getDialogPane().getProperties().put("auctionPayload", payload);
            } catch (RuntimeException exception) {
                String reason = exception.getMessage();
                if (reason == null || reason.isBlank()) {
                    reason = "Choose valid dates/times (dd/MM/yyyy and HH:mm) and a non-negative increment.";
                }
                UiUtils.alert(Alert.AlertType.WARNING, "Invalid Auction Schedule", reason);
                event.consume();
            }
        });

        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get().getButtonData() != ButtonBar.ButtonData.OK_DONE) return;
        JsonObject payload = (JsonObject) dialog.getDialogPane().getProperties().get("auctionPayload");
        if (payload != null) {
            sendAction("CREATE_AUCTION", payload, "Auction scheduled.");
        }
    }

    private static Button durationChip(String label, DatePicker startD, TextField startT,
                                       DatePicker endD, TextField endT, int plusHours) {
        Button btn = new Button(label);
        btn.getStyleClass().add("quick-chip");
        btn.setOnAction(e -> {
            try {
                LocalDate d = startD.getValue() != null ? startD.getValue() : LocalDate.now(UiUtils.VIETNAM_ZONE);
                LocalTime t = UiUtils.parse24HourTime(startT.getText());
                LocalDateTime target = LocalDateTime.of(d, t).plusHours(plusHours);
                endD.setValue(target.toLocalDate());
                endT.setText(target.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")));
            } catch (RuntimeException ignored) {
            }
        });
        return btn;
    }

    public static DatePicker datePicker(LocalDate initialDate) {
        DatePicker picker = new DatePicker(initialDate);
        picker.setPromptText("dd/MM/yyyy");
        picker.setPrefWidth(155);
        picker.setMinWidth(145);
        picker.setConverter(new StringConverter<>() {
            private final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/uuuu");

            @Override
            public String toString(LocalDate date) {
                return date == null ? "" : formatter.format(date);
            }

            @Override
            public LocalDate fromString(String value) {
                return value == null || value.isBlank() ? null : LocalDate.parse(value.trim(), formatter);
            }
        });
        return picker;
    }

    private static TextField timeField(LocalTime initialTime) {
        TextField field = field(initialTime.format(DateTimeFormatter.ofPattern("HH:mm")), "HH:mm");
        field.setPrefWidth(86);
        field.setMaxWidth(86);
        field.setAlignment(Pos.CENTER);
        return field;
    }

    private void sendAction(String command, JsonObject data, String successMessage) {
        ClientContext.get().api().send(command, data).whenComplete((response, error) -> Platform.runLater(() -> {
            if (error != null) {
                UiUtils.alert(Alert.AlertType.ERROR, "Request failed", UiUtils.rootMessage(error));
            } else if (!response.isSuccess()) {
                UiUtils.alert(Alert.AlertType.WARNING, "Unable to complete action", response.getMessage());
            } else {
                loadData();
            }
        }));
    }

    private static ImageView imageView(String base64, double width, double height) {
        ImageView view = new ImageView();
        view.setFitWidth(width);
        view.setFitHeight(height);
        view.setPreserveRatio(false);
        Image decoded = ImageCache.decode(base64, width * 2, height * 2, true);
        if (decoded != null) {
            view.setImage(decoded);
        }
        return view;
    }

    private static void addRow(GridPane grid, int row, String label, Node node) {
        Label caption = new Label(label);
        caption.getStyleClass().add("field-label");
        grid.add(caption, 0, row);
        grid.add(node, 1, row);
        GridPane.setHgrow(node, Priority.ALWAYS);
    }

    private static void setRowVisible(GridPane grid, int row, boolean visible) {
        for (Node node : grid.getChildren()) {
            Integer index = GridPane.getRowIndex(node);
            if (index != null && index == row) {
                node.setVisible(visible);
                node.setManaged(visible);
            }
        }
    }

    private static TextField field(String value, String prompt) {
        TextField field = new TextField(value);
        field.setPromptText(prompt);
        field.getStyleClass().add("text-input");
        return field;
    }

    private static String shortId(String id) {
        return id == null ? "" : (id.length() > 10 ? id.substring(0, 10) + "…" : id);
    }

    private record SellerSnapshot(
            List<JsonObject> products,
            List<JsonObject> auctions,
            Map<String, JsonObject> productsById,
            Set<String> auctionProductIds
    ) {
    }
}
