package com.ijse.gdse73.votingsystem;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.*;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.chart.PieChart;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.io.*;
import java.net.*;
import java.util.*;

public class VotingClient2 extends Application {

    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;

    private TextField usernameField;
    private Button connectBtn;
    private Label statusLabel;
    private ToggleGroup optionsGroup;
    private Button voteBtn;
    private PieChart pieChart;

    private final String serverHost = "127.0.0.1";
    private final int serverPort = 55555;

    @Override
    public void start(Stage primaryStage) {
        usernameField = new TextField();
        usernameField.setPromptText("Enter username");

        connectBtn = new Button("Connect");
        connectBtn.setOnAction(e -> connectToServer());

        HBox top = new HBox(10, new Label("Username:"), usernameField, connectBtn);
        top.setPadding(new Insets(10));

        // Options
        optionsGroup = new ToggleGroup();
        RadioButton optA = new RadioButton("Option A"); optA.setToggleGroup(optionsGroup);
        RadioButton optB = new RadioButton("Option B"); optB.setToggleGroup(optionsGroup);
        RadioButton optC = new RadioButton("Option C"); optC.setToggleGroup(optionsGroup);
        VBox optionsBox = new VBox(8, new Label("Options:"), optA, optB, optC);
        optionsBox.setPadding(new Insets(10));

        voteBtn = new Button("Submit Vote");
        voteBtn.setDisable(true);
        voteBtn.setOnAction(e -> sendVote());

        statusLabel = new Label("Not connected.");

        pieChart = new PieChart();
        pieChart.setTitle("Live Vote Distribution");
        ObservableList<PieChart.Data> pieData = FXCollections.observableArrayList(
                new PieChart.Data("Option A", 0),
                new PieChart.Data("Option B", 0),
                new PieChart.Data("Option C", 0)
        );
        pieChart.setData(pieData);

        VBox right = new VBox(10, pieChart, statusLabel);
        right.setPadding(new Insets(10));

        BorderPane root = new BorderPane();
        root.setTop(top);
        root.setLeft(optionsBox);
        root.setCenter(voteBtn);
        root.setRight(right);
        BorderPane.setMargin(voteBtn, new Insets(20));

        Scene scene = new Scene(root, 700, 350);
        primaryStage.setTitle("Distributed Voting Client");
        primaryStage.setScene(scene);
        primaryStage.show();

        // Enable vote button only when connected
        optionsGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            voteBtn.setDisable(newT == null || socket == null || socket.isClosed());
        });
    }

    private void connectToServer() {
        String username = usernameField.getText().trim();
        if (username.isEmpty()) {
            statusLabel.setText("Please enter a username first.");
            return;
        }
        connectBtn.setDisable(true);
        new Thread(() -> {
            try {
                socket = new Socket(serverHost, serverPort);
                out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
                in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
                // Send HELLO
                out.println("HELLO:" + username);
                out.flush();
                Platform.runLater(() -> statusLabel.setText("Connected as " + username));
                // Start listener
                startListener();
                Platform.runLater(() -> voteBtn.setDisable(optionsGroup.getSelectedToggle() == null));
            } catch (IOException ex) {
                ex.printStackTrace();
                Platform.runLater(() -> {
                    statusLabel.setText("Connection failed: " + ex.getMessage());
                    connectBtn.setDisable(false);
                });
            }
        }).start();
    }

    private void startListener() {
        Thread t = new Thread(() -> {
            String line;
            try {
                while ((line = in.readLine()) != null) {
                    final String msg = line.trim();
                    if (msg.startsWith("RESULT:")) {
                        // parse results and update chart
                        String payload = msg.substring("RESULT:".length());
                        Map<String, Integer> map = parseResult(payload);
                        Platform.runLater(() -> updateChart(map));
                    } else if (msg.startsWith("VOTED")) {
                        Platform.runLater(() -> {
                            statusLabel.setText("Your vote was accepted.");
                            voteBtn.setDisable(true);
                        });
                    } else if (msg.startsWith("WELCOME:")) {
                        Platform.runLater(() -> statusLabel.setText("Welcome: " + msg.substring("WELCOME:".length())));
                    } else if (msg.startsWith("ERROR:")) {
                        Platform.runLater(() -> statusLabel.setText("Server error: " + msg.substring("ERROR:".length())));
                    }
                }
            } catch (IOException e) {
                Platform.runLater(() -> statusLabel.setText("Disconnected from server."));
            } finally {
                cleanup();
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private Map<String, Integer> parseResult(String payload) {
        Map<String, Integer> map = new HashMap<>();
        if (payload.isEmpty()) return map;
        String[] parts = payload.split(",");
        for (String p : parts) {
            String[] kv = p.split("=");
            if (kv.length == 2) {
                String k = kv[0].trim();
                int v;
                try {
                    v = Integer.parseInt(kv[1].trim());
                } catch (NumberFormatException ex) { v = 0; }
                map.put(k, v);
            }
        }
        return map;
    }

    private void updateChart(Map<String, Integer> map) {
        for (PieChart.Data data : pieChart.getData()) {
            Integer val = map.getOrDefault(data.getName(), 0);
            data.setPieValue(val);
        }
    }

    private void sendVote() {
        if (socket == null || socket.isClosed()) {
            statusLabel.setText("Not connected.");
            return;
        }
        Toggle toggle = optionsGroup.getSelectedToggle();
        if (toggle == null) {
            statusLabel.setText("Select an option first.");
            return;
        }
        String option = ((RadioButton) toggle).getText();
        // Send vote in background
        new Thread(() -> {
            out.println("VOTE:" + option);
            out.flush();
        }).start();
    }

    private void cleanup() {
        try {
            if (socket != null && !socket.isClosed()) socket.close();
        } catch (IOException ignored) {}
        Platform.runLater(() -> connectBtn.setDisable(false));
    }

    @Override
    public void stop() throws Exception {
        cleanup();
        super.stop();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
