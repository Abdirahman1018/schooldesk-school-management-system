package com.schooldesk.desktop;

import java.net.URI;
import java.net.URISyntaxException;
import javafx.concurrent.Worker;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;

public final class DesktopController {
    private static final String DEFAULT_URL = "http://localhost:8080";

    @FXML private WebView schoolApp;
    @FXML private TextField serverAddress;
    @FXML private Label connectionStatus;
    @FXML private Button reconnectButton;
    @FXML private VBox connectionOverlay;

    @FXML
    private void initialize() {
        String configured = System.getProperty("schooldesk.url", DEFAULT_URL);
        serverAddress.setText(configured);
        WebEngine engine = schoolApp.getEngine();
        engine.setJavaScriptEnabled(true);
        engine.getLoadWorker().stateProperty().addListener((observable, oldState, newState) -> {
            if (newState == Worker.State.SUCCEEDED) {
                connectionStatus.setText("Connected to school system");
                connectionStatus.getStyleClass().setAll("connection-status", "connected");
                connectionOverlay.setVisible(false);
                connectionOverlay.setManaged(false);
                reconnectButton.setDisable(false);
            } else if (newState == Worker.State.FAILED) {
                connectionStatus.setText("Server unavailable — start SchoolDesk in NetBeans, then reconnect");
                connectionStatus.getStyleClass().setAll("connection-status", "disconnected");
                connectionOverlay.setVisible(true);
                connectionOverlay.setManaged(true);
            } else if (newState == Worker.State.RUNNING) {
                connectionStatus.setText("Connecting to school system…");
                connectionStatus.getStyleClass().setAll("connection-status");
            }
        });
        connect();
    }

    @FXML
    private void reconnect() {
        connect();
    }

    private void connect() {
        String value = serverAddress.getText().trim();
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme();
            boolean allowedScheme = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
            boolean localAddress = "localhost".equalsIgnoreCase(uri.getHost())
                    || "127.0.0.1".equals(uri.getHost()) || "::1".equals(uri.getHost());
            if (!allowedScheme || uri.getHost() == null || (!"https".equalsIgnoreCase(scheme) && !localAddress)) {
                throw new URISyntaxException(value, "Enter a local http://localhost address or an https:// school server.");
            }
            String destination = uri.toString().replaceAll("/+$", "");
            serverAddress.setText(destination);
            connectionOverlay.setVisible(true);
            connectionOverlay.setManaged(true);
            schoolApp.getEngine().load(destination);
        } catch (URISyntaxException | IllegalArgumentException exception) {
            connectionStatus.setText(exception.getMessage());
            connectionStatus.getStyleClass().setAll("connection-status", "disconnected");
        } catch (LinkageError | RuntimeException exception) {
            connectionStatus.setText("Could not open the local web view. Start SchoolDesk in NetBeans, then reconnect.");
            connectionStatus.getStyleClass().setAll("connection-status", "disconnected");
            connectionOverlay.setVisible(true);
            connectionOverlay.setManaged(true);
        }
    }
}
