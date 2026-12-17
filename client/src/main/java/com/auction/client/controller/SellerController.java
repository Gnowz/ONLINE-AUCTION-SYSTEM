package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionData;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class SellerController {
    @FXML private Label productCount;
    @FXML private Label listedCount;
    @FXML private Label availableCount;
    @FXML private VBox productList;

    private List<JsonObject> ownedProducts = new ArrayList<>();
    private Set<String> auctionProductIds = new HashSet<>();

    @FXML private void initialize() { loadData(); }
    @FXML private void refresh() { loadData(); }

    private void loadData() {
        productList.getChildren().setAll(new Label("Loading your inventory…"));
        var productsFuture = ClientContext.get().api().send("GET_PRODUCTS", new JsonObject());
        var auctionsFuture = ClientContext.get().api().send("GET_AUCTIONS", new JsonObject());
        productsFuture.thenCombine(auctionsFuture, (productsResponse, auctionsResponse) -> {
            if (!productsResponse.isSuccess()) throw new IllegalStateException(productsResponse.getMessage());
            if (!auctionsResponse.isSuccess()) throw new IllegalStateException(auctionsResponse.getMessage());
            JsonArray products = AuctionData.array(productsResponse.getData(), "products");
            JsonArray auctions = AuctionData.array(auctionsResponse.getData(), "auctions");
            List<JsonObject> owned = new ArrayList<>();
            Set<String> listed = new HashSet<>();
            String sellerId = ClientContext.get().session().getUserId();
            for (int i = 0; i < products.size(); i++) {
                JsonObject item = products.get(i).getAsJsonObject();
                if (sellerId.equals(AuctionData.value(item, "sellerId"))) owned.add(item);
            }
            for (int i = 0; i < auctions.size(); i++) {
                JsonObject auction = auctions.get(i).getAsJsonObject();
                if (sellerId.equals(AuctionData.value(auction, "sellerId"))) {
                    listed.add(AuctionData.value(auction, "itemId"));
                }
            }
            return new Inventory(owned, listed);
        }).whenComplete((inventory, error) -> Platform.runLater(() -> {
            if (error != null) {
                productList.getChildren().setAll(UiUtils.emptyState("Inventory unavailable", message(error)));
                productCount.setText("—"); listedCount.setText("—"); availableCount.setText("—");
                return;
            }
            ownedProducts = inventory.products();
            auctionProductIds = inventory.auctionProductIds();
            productCount.setText(String.valueOf(ownedProducts.size()));
            listedCount.setText(String.valueOf(ownedProducts.stream()
                    .filter(item -> auctionProductIds.contains(AuctionData.value(item, "itemId"))).count()));
            availableCount.setText(String.valueOf(ownedProducts.size() - auctionProductIds.size()));
            renderProducts();
        }));
    }

    private void renderProducts() {
        if (ownedProducts.isEmpty()) {
            productList.getChildren().setAll(UiUtils.emptyState("Your catalog is empty",
                    "Create a product to start building your auction inventory."));
            return;
        }
        List<Node> rows = new ArrayList<>();
        for (JsonObject product : ownedProducts) {
            String itemId = AuctionData.value(product, "itemId");
            boolean listed = auctionProductIds.contains(itemId);
            VBox info = new VBox(4);
            Label name = new Label(AuctionData.value(product, "name")); name.getStyleClass().add("inventory-name");
            Label meta = new Label(AuctionData.value(product, "type") + "  ·  "
                    + UiUtils.money(AuctionData.value(product, "startingPrice"))
                    + "  ·  ID " + shortId(itemId));
            meta.getStyleClass().add("inventory-meta");
            info.getChildren().addAll(name, meta);
            Region spacer = new Region(); HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
            Label status = new Label(listed ? "LISTED" : "NOT LISTED");
            status.getStyleClass().addAll("status-pill", "status-other");
            HBox actions = new HBox(7); actions.setAlignment(Pos.CENTER_RIGHT);
            if (listed) {
                Button view = new Button("Listed"); view.getStyleClass().add("button-ghost"); view.setDisable(true);
                actions.getChildren().add(view);
            } else {
                Button edit = new Button("Edit"); edit.getStyleClass().add("button-ghost");
                edit.setOnAction(event -> editProduct(product));
                Button delete = new Button("Delete"); delete.getStyleClass().add("button-ghost");
                delete.setStyle("-fx-text-fill: #A45F53;");
                delete.setOnAction(event -> deleteProduct(product));
                Button auction = new Button("Create auction →"); auction.getStyleClass().add("button-primary");
                auction.setStyle("-fx-padding: 8px 11px; -fx-font-size: 10px;");
                auction.setOnAction(event -> createAuction(product));
                actions.getChildren().addAll(edit, delete, auction);
            }
            ImageView thumbnail = imageView(AuctionData.value(product, "imageData"), 76, 64);
            HBox row = new HBox(14, thumbnail, info, spacer, status, actions);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("inventory-row");
            rows.add(row);
        }
        productList.getChildren().setAll(rows);
    }

    @FXML
    private void createProduct() {
        Dialog<ButtonType> dialog = productDialog(null, false);
        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get().getButtonData() != ButtonBar.ButtonData.OK_DONE) return;
        JsonObject data = (JsonObject) dialog.getDialogPane().getProperties().get("productPayload");
        if (data == null) return;
        sendAction("CREATE_PRODUCT", data, "Product created successfully.");
    }

    private void editProduct(JsonObject product) {
        Dialog<ButtonType> dialog = productDialog(product, true);
        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get().getButtonData() != ButtonBar.ButtonData.OK_DONE) return;
        JsonObject data = (JsonObject) dialog.getDialogPane().getProperties().get("productPayload");
        if (data == null) return;
        sendAction("UPDATE_PRODUCT", data, "Product updated successfully.");
    }

    private Dialog<ButtonType> productDialog(JsonObject existing, boolean edit) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(edit ? "Edit product" : "Create product");
        dialog.setHeaderText(edit ? "Update product details" : "Add a product to your catalog");
        ButtonType save = new ButtonType(edit ? "Save changes" : "Create product", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button);
        dialog.getDialogPane().getStylesheets().add(getClass().getResource("/com/auction/client/css/app.css").toExternalForm());

        TextField name = field(existing == null ? "" : AuctionData.value(existing, "name"), "Product name");
        TextField description = field(existing == null ? "" : AuctionData.value(existing, "description"), "Product description");
        TextField price = field(existing == null ? "" : AuctionData.value(existing, "startingPrice"), "Starting price (VND)");
        ComboBox<String> type = new ComboBox<>(); type.getItems().setAll("ELECTRONICS", "ART", "VEHICLE");
        type.setMaxWidth(Double.MAX_VALUE);
        if (existing != null) type.setValue(AuctionData.value(existing, "type")); else type.getSelectionModel().selectFirst();
        if (edit) type.setDisable(true);

        TextField brand = field(existing == null ? "" : AuctionData.value(existing, "brand"), "Brand");
        TextField warranty = field(existing == null ? "" : AuctionData.value(existing, "warrantyMonths"), "Warranty months");
        TextField artist = field(existing == null ? "" : AuctionData.value(existing, "artist"), "Artist");
        TextField creationYear = field(existing == null ? "" : AuctionData.value(existing, "creationYear"), "Creation year");
        TextField manufactureYear = field(existing == null ? "" : AuctionData.value(existing, "manufactureYear"), "Manufacture year");
        TextField mileage = field(existing == null ? "" : AuctionData.value(existing, "mileageKm"), "Mileage (km)");
        final String[] selectedImage = { existing == null ? "" : AuctionData.value(existing, "imageData") };
        ImageView preview = imageView(selectedImage[0], 150, 112);
        preview.setPreserveRatio(true);
        Button chooseImage = new Button("Choose image…"); chooseImage.getStyleClass().add("button-secondary");
        Button removeImage = new Button("Remove image"); removeImage.getStyleClass().add("button-ghost");
        Label imageHint = new Label("PNG, JPG or WebP · up to 1 MB"); imageHint.getStyleClass().add("muted-small");
        chooseImage.setOnAction(event -> {
            FileChooser chooser = new FileChooser(); chooser.setTitle("Choose product image");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Product images", "*.png", "*.jpg", "*.jpeg", "*.webp"));
            File file = chooser.showOpenDialog(dialog.getOwner());
            if (file == null) return;
            try {
                byte[] bytes = Files.readAllBytes(file.toPath());
                if (bytes.length > 1024 * 1024) { UiUtils.alert(Alert.AlertType.WARNING, "Image too large", "Please choose an image no larger than 1 MB."); return; }
                String mime = Files.probeContentType(file.toPath());
                if (mime == null || !mime.startsWith("image/")) { UiUtils.alert(Alert.AlertType.WARNING, "Unsupported image", "Choose a PNG, JPG or WebP image."); return; }
                selectedImage[0] = Base64.getEncoder().encodeToString(bytes);
                preview.setImage(new Image(new java.io.ByteArrayInputStream(bytes), 150, 112, true, true));
                imageHint.setText(file.getName());
            } catch (IOException ex) { UiUtils.alert(Alert.AlertType.ERROR, "Cannot read image", ex.getMessage()); }
        });
        removeImage.setOnAction(event -> { selectedImage[0] = ""; preview.setImage(null); imageHint.setText("No image selected"); });
        VBox imagePanel = new VBox(8, new Label("Product photo"), preview, new HBox(8, chooseImage, removeImage), imageHint);
        imagePanel.getStyleClass().add("image-picker-panel");

        GridPane grid = new GridPane(); grid.setHgap(12); grid.setVgap(10); grid.setPadding(new Insets(8));
        addRow(grid, 0, "Name", name); addRow(grid, 1, "Description", description);
        addRow(grid, 2, "Starting price", price);
        if (!edit) addRow(grid, 3, "Product type", type);
        int offset = edit ? 3 : 4;
        addRow(grid, offset, "Detail", brand);
        addRow(grid, offset + 1, "Detail", warranty);
        addRow(grid, offset + 2, "Detail", artist);
        addRow(grid, offset + 3, "Detail", creationYear);
        addRow(grid, offset + 4, "Detail", manufactureYear);
        addRow(grid, offset + 5, "Detail", mileage);
        if (edit) {
            for (int i = offset; i < offset + 6; i++) {
                int currentRow = i;
                grid.getChildren().stream()
                        .filter(node -> GridPane.getRowIndex(node) != null && GridPane.getRowIndex(node) == currentRow)
                        .forEach(node -> { node.setVisible(false); node.setManaged(false); });
            }
        }
        Runnable updateExtras = () -> {
            if (edit) return;
            String selected = type.getValue();
            boolean electronics = "ELECTRONICS".equals(selected);
            boolean art = "ART".equals(selected);
            boolean vehicle = "VEHICLE".equals(selected);
            setRow(grid, offset, electronics || vehicle, electronics ? "Brand" : "Brand", brand);
            setRow(grid, offset + 1, electronics, "Warranty months", warranty);
            setRow(grid, offset + 2, art, "Artist", artist);
            setRow(grid, offset + 3, art, "Creation year", creationYear);
            setRow(grid, offset + 4, vehicle, "Manufacture year", manufactureYear);
            setRow(grid, offset + 5, vehicle, "Mileage (km)", mileage);
        };
        type.setOnAction(event -> updateExtras.run());
        updateExtras.run();
        VBox formContent = new VBox(14, grid, imagePanel);
        formContent.setPadding(new Insets(4));
        ScrollPane formScroll = new ScrollPane(formContent); formScroll.setFitToWidth(true); formScroll.setPrefViewportHeight(520); formScroll.getStyleClass().add("form-scroll");
        dialog.getDialogPane().setContent(formScroll);
        dialog.getDialogPane().setPrefWidth(620);
        Node saveButton = dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            String selectedType = edit ? AuctionData.value(existing, "type") : type.getValue();
            if (name.getText().isBlank() || description.getText().isBlank()) {
                UiUtils.alert(Alert.AlertType.WARNING, "Check product details", "Name and description are required.");
                event.consume(); return;
            }
            try {
                BigDecimal amount = new BigDecimal(price.getText().trim());
                if (amount.signum() <= 0) throw new NumberFormatException();
                JsonObject payload = new JsonObject();
                payload.addProperty("name", name.getText().trim());
                payload.addProperty("description", description.getText().trim());
                payload.addProperty("startingPrice", amount.toPlainString());
                payload.addProperty("imageData", selectedImage[0]);
                if (edit) {
                    payload.addProperty("itemId", AuctionData.value(existing, "itemId"));
                } else {
                    payload.addProperty("type", selectedType);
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
                        default -> throw new IllegalArgumentException("Choose a product type.");
                    }
                }
                dialog.getDialogPane().getProperties().put("productPayload", payload);
            } catch (RuntimeException exception) {
                UiUtils.alert(Alert.AlertType.WARNING, "Check product details",
                        "Enter a valid price and complete the required product-specific fields.");
                event.consume();
            }
        });
        return dialog;
    }

    private void deleteProduct(JsonObject product) {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete '" + AuctionData.value(product, "name") + "'? This cannot be undone.",
                ButtonType.CANCEL, ButtonType.OK);
        confirmation.setTitle("Delete product"); confirmation.setHeaderText(null);
        confirmation.showAndWait().ifPresent(button -> {
            if (button == ButtonType.OK) {
                JsonObject data = new JsonObject(); data.addProperty("itemId", AuctionData.value(product, "itemId"));
                sendAction("DELETE_PRODUCT", data, "Product deleted successfully.");
            }
        });
    }

    private void createAuction(JsonObject product) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Create auction"); dialog.setHeaderText("Schedule " + AuctionData.value(product, "name"));
        ButtonType create = new ButtonType("Create auction", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(create, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button);
        dialog.getDialogPane().getStylesheets().add(getClass().getResource("/com/auction/client/css/app.css").toExternalForm());
        TextField start = field(Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString(), "2026-12-18T10:00:00Z");
        TextField end = field(Instant.now().plusSeconds(90000).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString(), "2026-12-19T10:00:00Z");
        TextField step = field("0", "Minimum bid step (VND)");
        GridPane grid = new GridPane(); grid.setHgap(12); grid.setVgap(10); grid.setPadding(new Insets(8));
        addRow(grid, 0, "Start time (ISO-8601 UTC)", start);
        addRow(grid, 1, "End time (ISO-8601 UTC)", end);
        addRow(grid, 2, "Minimum bid step", step);
        Label note = new Label("Use UTC timestamps ending in Z. Start must be in the future; end must follow start.");
        note.setWrapText(true); note.getStyleClass().add("muted");
        VBox box = new VBox(12, grid, note); dialog.getDialogPane().setContent(box); dialog.getDialogPane().setPrefWidth(570);
        Node createButton = dialog.getDialogPane().lookupButton(create);
        createButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            try {
                Instant startInstant = Instant.parse(start.getText().trim());
                Instant endInstant = Instant.parse(end.getText().trim());
                BigDecimal minStep = new BigDecimal(step.getText().trim());
                if (!startInstant.isAfter(Instant.now()) || !endInstant.isAfter(startInstant) || minStep.signum() < 0) {
                    throw new IllegalArgumentException();
                }
                JsonObject payload = new JsonObject();
                payload.addProperty("itemId", AuctionData.value(product, "itemId"));
                payload.addProperty("startTime", startInstant.toString());
                payload.addProperty("endTime", endInstant.toString());
                payload.addProperty("minBidStep", minStep.toPlainString());
                dialog.getDialogPane().getProperties().put("auctionPayload", payload);
            } catch (RuntimeException exception) {
                UiUtils.alert(Alert.AlertType.WARNING, "Invalid auction schedule", "Enter valid future ISO-8601 timestamps and a non-negative minimum bid step.");
                event.consume();
            }
        });
        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get().getButtonData() != ButtonBar.ButtonData.OK_DONE) return;
        JsonObject payload = (JsonObject) dialog.getDialogPane().getProperties().get("auctionPayload");
        if (payload != null) sendAction("CREATE_AUCTION", payload, "Auction created successfully.");
    }

    private void sendAction(String command, JsonObject data, String successMessage) {
        ClientContext.get().api().send(command, data).whenComplete((response, error) -> Platform.runLater(() -> {
            if (error != null) UiUtils.alert(Alert.AlertType.ERROR, "Request failed", message(error));
            else if (!response.isSuccess()) UiUtils.alert(Alert.AlertType.WARNING, "Unable to complete action", response.getMessage());
            else UiUtils.alert(Alert.AlertType.INFORMATION, "Success", successMessage);
            if (error == null && response != null && response.isSuccess()) loadData();
        }));
    }


    private static ImageView imageView(String base64, double width, double height) {
        ImageView view = new ImageView(); view.setFitWidth(width); view.setFitHeight(height); view.setPreserveRatio(false);
        view.setStyle("-fx-background-color: #EEF1F5; -fx-background-radius: 10px;");
        if (base64 != null && !base64.isBlank()) {
            try { view.setImage(new Image(new java.io.ByteArrayInputStream(Base64.getDecoder().decode(base64)), width, height, true, true)); }
            catch (IllegalArgumentException ignored) { }
        }
        return view;
    }

    private static void addRow(GridPane grid, int row, String label, Node node) {
        Label caption = new Label(label); caption.getStyleClass().add("field-label");
        grid.add(caption, 0, row); grid.add(node, 1, row); GridPane.setHgrow(node, javafx.scene.layout.Priority.ALWAYS);
    }

    private static void setRow(GridPane grid, int row, boolean visible, String label, Node field) {
        for (Node node : new ArrayList<>(grid.getChildren())) {
            Integer index = GridPane.getRowIndex(node);
            if (index != null && index == row) {
                node.setVisible(visible); node.setManaged(visible);
                if (GridPane.getColumnIndex(node) != null && GridPane.getColumnIndex(node) == 0 && node instanceof Label caption) caption.setText(label);
            }
        }
    }

    private static TextField field(String value, String prompt) {
        TextField field = new TextField(value); field.setPromptText(prompt); field.getStyleClass().add("text-input"); return field;
    }
    private static String shortId(String id) { return id.length() > 12 ? id.substring(0, 12) + "…" : id; }
    private static String message(Throwable error) {
        Throwable cause = error; while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "Unexpected network error." : cause.getMessage();
    }
    private record Inventory(List<JsonObject> products, Set<String> auctionProductIds) { }
}
