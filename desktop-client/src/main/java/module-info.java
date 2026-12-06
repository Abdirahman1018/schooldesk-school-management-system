module com.schooldesk.desktop {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.web;

    exports com.schooldesk.desktop;
    opens com.schooldesk.desktop to javafx.fxml;
}
