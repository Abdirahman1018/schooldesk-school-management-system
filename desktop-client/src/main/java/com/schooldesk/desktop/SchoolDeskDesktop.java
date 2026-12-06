package com.schooldesk.desktop;

import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class SchoolDeskDesktop extends Application {
    @Override
    public void start(Stage stage) throws IOException {
        FXMLLoader loader = new FXMLLoader(
                SchoolDeskDesktop.class.getResource("/com/schooldesk/desktop/shell.fxml"));
        Scene scene = new Scene(loader.load());
        scene.getStylesheets().add(SchoolDeskDesktop.class
                .getResource("/com/schooldesk/desktop/shell.css").toExternalForm());
        stage.setTitle("SchoolDesk — School Management System");
        stage.setMinWidth(800);
        stage.setMinHeight(560);
        stage.setScene(scene);
        stage.setMaximized(true);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
