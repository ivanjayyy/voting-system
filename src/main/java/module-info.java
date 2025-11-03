module com.ijse.gdse73.votingsystem {
    requires javafx.controls;
    requires javafx.fxml;


    opens com.ijse.gdse73.votingsystem to javafx.fxml;
    exports com.ijse.gdse73.votingsystem;
}