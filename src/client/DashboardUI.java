package client;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.util.Duration;
import shared.AlarmCallback;
import shared.FireAlarmService;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class DashboardUI extends Application implements AlarmCallback {
    private Label systemStatusLabel, serverStatusHeader, timeLabel;
    private Text lastAlertText, alertsTodayCount, activeSensorsCount, connectedNodesCount, protocolUsedText;
    private FlowPane sensorNodesList;
    private VBox buildingMapContent, alertModalPane, logContainer;
    private ComboBox<String> locationSelector, protocolSelector; 
    private FireAlarmService connectedServer;
    private long triggerStartTime = 0; 
    
    // Final Cyberpunk Palette
    private final String BG_DEEP = "#050810";
    private final String BG_PANEL = "#0a0f1e";
    private final String BG_CARD = "#0d1528";
    private final String BORDER_COLOR = "#1a2744";
    private final String ACCENT_CYAN = "#00d4ff";
    private final String ACCENT_RED = "#ff2b2b";
    private final String ACCENT_GREEN = "#00e676";
    private final String TEXT_PRIMARY = "#e8edf8";
    private final String TEXT_DIM = "#5a6b8a";

    private Map<String, String> buildingData = new LinkedHashMap<>();
    private Set<String> activeFires = new HashSet<>();
    private int totalAlertsToday = 0;

    public DashboardUI() {
        buildingData.put("SENSOR-005", "Floor 4 - Cafeteria");
        buildingData.put("SENSOR-004", "Floor 3B - Chemistry Lab");
        buildingData.put("SENSOR-003", "Floor 3A - Biology Lab");
        buildingData.put("SENSOR-002", "Floor 2 - Security Desk");
        buildingData.put("SENSOR-001", "Floor 1 - Reception");
        buildingData.put("SENSOR-006", "Basement - Server Room");
    }

    @Override
    public void start(Stage primaryStage) {
        StackPane root = new StackPane();
        root.setStyle("-fx-background-color: " + BG_DEEP + ";");

        VBox dashboardContent = new VBox(15);
        dashboardContent.setPadding(new Insets(20));

        HBox headerPanel = createHeader();
        HBox statsPanel = createStatsPanel();
        HBox mainPanel = createMainPanel();
        HBox controlsPanel = createControlsPanel();
        VBox logsPanel = createLogsPanel();

        dashboardContent.getChildren().addAll(headerPanel, statsPanel, mainPanel, controlsPanel, logsPanel);

        alertModalPane = createAlertModal();
        alertModalPane.setVisible(false);

        root.getChildren().addAll(dashboardContent, alertModalPane);

        Scene scene = new Scene(root, 1200, 920); 
        primaryStage.setTitle("FIREGUARD Distributed Dashboard");
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(e -> System.exit(0));
        primaryStage.show();

        Thread clock = new Thread(() -> {
            while (true) {
                Platform.runLater(() -> {
                    if (timeLabel != null) timeLabel.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
                });
                try { Thread.sleep(1000); } catch (Exception e) {}
            }
        });
        clock.setDaemon(true);
        clock.start();

        renderUI();
        connectToServer(); // Calling the method that is now included below!
    }

    private void renderUI() {
        buildingMapContent.getChildren().clear();
        sensorNodesList.getChildren().clear();

        for (Map.Entry<String, String> entry : buildingData.entrySet()) {
            boolean isFire = activeFires.contains(entry.getKey());
            String color = isFire ? ACCENT_RED : ACCENT_GREEN; 
            addMapFloor(entry.getValue(), entry.getKey(), color);
            addSensorNode(entry.getKey(), entry.getValue().length() > 12 ? entry.getValue().substring(0, 12) + "..." : entry.getValue(), color, isFire);
        }

        alertsTodayCount.setText(String.valueOf(totalAlertsToday));
        connectedNodesCount.setText(String.valueOf(buildingData.size()));

        if (activeFires.isEmpty()) {
            systemStatusLabel.setText("🟢 NORMAL");
            systemStatusLabel.setTextFill(Color.web(ACCENT_GREEN));
        } else {
            systemStatusLabel.setText("🚨 ALERT (" + activeFires.size() + ")");
            systemStatusLabel.setTextFill(Color.web(ACCENT_RED));
        }
    }

    // ==========================================
    // 🔗 NETWORK LOGIC & ACTION METHODS
    // ==========================================

    private void connectToServer() { 
        try { 
            UnicastRemoteObject.exportObject(this, 0); 
            Registry registry = LocateRegistry.getRegistry("localhost", 1099); 
            try { 
                connectedServer = (FireAlarmService) registry.lookup("MainServer"); 
                serverStatusHeader.setText("SERVER: MAIN ACTIVE"); 
            } catch (Exception e) { 
                connectedServer = (FireAlarmService) registry.lookup("BackupServer"); 
                serverStatusHeader.setText("SERVER: BACKUP ACTIVE"); 
            } 
            connectedServer.registerDashboard(this); 
            logMessage("INFO", "NETWORK", "RMI Connection Established Successfully."); 
        } catch (Exception e) { 
            logMessage("CRITICAL", "NETWORK", "Could not connect to network!"); 
            serverStatusHeader.setText("OFFLINE"); 
            serverStatusHeader.setTextFill(Color.RED); 
        } 
    }

    private void handlePing() {
        if (connectedServer != null) {
            try {
                long start = System.currentTimeMillis();
                boolean alive = connectedServer.heartbeat();
                long ping = System.currentTimeMillis() - start;
                if(alive) {
                    logMessage("INFO", "HEARTBEAT-MONITOR", "✓ Server ping successful (" + ping + "ms)");
                }
            } catch (Exception ex) {
                logMessage("CRITICAL", "HEARTBEAT-MONITOR", "⚠ Node OFFLINE (no heartbeat returned)");
            }
        } else {
            logMessage("CRITICAL", "NETWORK", "Cannot ping. No active connection.");
        }
    }

    private void handleTriggerAlert() {
        String selection = locationSelector.getValue(); 
        String protocol = protocolSelector.getValue(); 
        if (selection != null && connectedServer != null) {
            try {
                String[] parts = selection.split(":");
                triggerStartTime = System.currentTimeMillis(); 
                logMessage("INFO", "NETWORK-CLIENT", "Requesting trigger via [" + protocol + "]...");
                connectedServer.triggerAlarm(parts[0].trim(), parts[1].trim(), protocol);
            } catch (Exception ex) {
                logMessage("ERROR", "NETWORK-CLIENT", "RMI connection failed.");
            }
        }
    }

    @Override
    public void onFireAlert(String sensorId, String location, String protocol) {
        Platform.runLater(() -> {
            long latency = triggerStartTime > 0 ? (System.currentTimeMillis() - triggerStartTime) : 0;
            String latencyText = latency > 0 ? " | Latency=" + latency + "ms" : "";
            triggerStartTime = 0; 
            
            logMessage("ALERT", "BROADCAST", "Notifying Displays | 🔥 FIRE ALERT | Sensor=" + sensorId + " | Loc=" + location + latencyText);
            logMessage("CRITICAL", sensorId, "🔥 FIRE ALERT | Sensor=" + sensorId + " | Loc=" + location + " | Severity=CRITICAL");
            
            activeFires.add(sensorId);
            totalAlertsToday++;
            lastAlertText.setText(location);
            protocolUsedText.setText("Routed via: " + protocol); 
            alertModalPane.setVisible(true);
            renderUI();
        });
    }

    @Override
    public void onSystemReset() {
        Platform.runLater(() -> {
            logMessage("INFO", "MONITOR", "✓ System normal. Alarms cleared.");
            activeFires.clear();
            alertModalPane.setVisible(false);
            renderUI();
        });
    }

    // ==========================================
    // 🎨 UI COMPONENT BUILDERS
    // ==========================================

    private VBox createLogsPanel() {
        VBox logsSection = new VBox(0);
        logsSection.setStyle("-fx-border-color: " + BORDER_COLOR + "; -fx-border-radius: 8px; -fx-background-color: " + BG_PANEL + ";");
        
        HBox logHeader = new HBox();
        logHeader.setPadding(new Insets(8, 15, 8, 15));
        logHeader.setStyle("-fx-background-color: #11141a; -fx-border-color: " + BORDER_COLOR + "; -fx-border-width: 0 0 1 0; -fx-background-radius: 8px 8px 0 0;");
        logHeader.setAlignment(Pos.CENTER_LEFT);
        
        Label logTitle = new Label("📋 LIVE SYSTEM LOGS");
        logTitle.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
        logTitle.setTextFill(Color.web(TEXT_DIM));
        
        Region logSpacer = new Region(); HBox.setHgrow(logSpacer, Priority.ALWAYS);
        
        Button clearLogsBtn = new Button("CLEAR");
        clearLogsBtn.setStyle("-fx-background-color: transparent; -fx-text-fill: " + TEXT_DIM + "; -fx-border-color: " + BORDER_COLOR + "; -fx-font-size: 10px; -fx-cursor: hand;");
        clearLogsBtn.setOnAction(e -> logContainer.getChildren().clear());
        logHeader.getChildren().addAll(logTitle, logSpacer, clearLogsBtn);

        logContainer = new VBox();
        logContainer.setStyle("-fx-background-color: " + BG_DEEP + ";");
        
        ScrollPane logScrollPane = new ScrollPane(logContainer);
        logScrollPane.setPrefHeight(280); 
        logScrollPane.setFitToWidth(true);
        logScrollPane.setStyle("-fx-background: " + BG_DEEP + "; -fx-border-color: transparent;");
        logScrollPane.vvalueProperty().bind(logContainer.heightProperty()); 
        
        logsSection.getChildren().addAll(logHeader, logScrollPane);
        return logsSection;
    }

    private void logMessage(String level, String source, String msg) {
        Platform.runLater(() -> {
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss.SSS"));
            HBox row = new HBox(15); row.setPadding(new Insets(6, 12, 6, 12)); row.setAlignment(Pos.CENTER_LEFT);

            String rowBg = BG_DEEP; String levelBg = "#4a5568"; String levelTextFill = "#ffffff";
            switch (level.toUpperCase()) {
                case "INFO": rowBg = "#0b1221"; levelBg = "#0277bd"; break;
                case "ALERT": rowBg = "#2d1b16"; levelBg = "#e65100"; break;
                case "CRITICAL": rowBg = "#301216"; levelBg = "#b71c1c"; break;
                case "WARNING": case "ERROR": rowBg = "#262312"; levelBg = "#fbc02d"; levelTextFill = "#000000"; break;
            }
            row.setStyle("-fx-background-color: " + rowBg + "; -fx-border-color: #1a2332; -fx-border-width: 0 0 1 0;");

            Label timeLbl = new Label(time); timeLbl.setFont(Font.font("Consolas", 12)); timeLbl.setTextFill(Color.web("#5c6bc0")); timeLbl.setMinWidth(95);

            Label levelLbl = new Label(level.toUpperCase());
            levelLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            levelLbl.setTextFill(Color.web(levelTextFill));
            levelLbl.setStyle("-fx-background-color: " + levelBg + "; -fx-padding: 3 8 3 8; -fx-background-radius: 4px;");
            levelLbl.setMinWidth(75); levelLbl.setAlignment(Pos.CENTER);

            Label sourceLbl = new Label(source.toUpperCase());
            sourceLbl.setFont(Font.font("Consolas", FontWeight.BOLD, 12));
            sourceLbl.setTextFill(Color.web(ACCENT_CYAN));
            sourceLbl.setMinWidth(140);

            Label msgLbl = new Label("→ " + msg);
            msgLbl.setFont(Font.font("Consolas", 12));
            msgLbl.setTextFill(Color.web(TEXT_PRIMARY)); 

            row.getChildren().addAll(timeLbl, levelLbl, sourceLbl, msgLbl);
            logContainer.getChildren().add(row);
            if (logContainer.getChildren().size() > 60) logContainer.getChildren().remove(0);
        });
    }

    private HBox createControlsPanel() {
        HBox controls = new HBox(15);
        controls.setPadding(new Insets(15, 20, 15, 20));
        controls.setAlignment(Pos.CENTER_RIGHT);
        controls.setStyle("-fx-background-color: " + BG_PANEL + "; -fx-background-radius: 8px; border: 1px solid " + BORDER_COLOR + ";");
        Label controlTitle = new Label("⚙ CONTROLS:"); controlTitle.setTextFill(Color.web(TEXT_DIM));

        locationSelector = new ComboBox<>();
        locationSelector.setStyle("-fx-background-color: " + BG_CARD + "; -fx-text-fill: green; -fx-font-family: 'Consolas';");
        for (Map.Entry<String, String> entry : buildingData.entrySet()) {
            locationSelector.getItems().add(entry.getKey() + ": " + entry.getValue());
        }
        locationSelector.getSelectionModel().select(2);

        protocolSelector = new ComboBox<>();
        protocolSelector.setStyle("-fx-background-color: " + BG_CARD + "; -fx-text-fill: " + ACCENT_CYAN + ";");
        protocolSelector.getItems().addAll("Java RMI (Native)", "gRPC (Simulated)", "CORBA (Simulated)", "Standard RPC");
        protocolSelector.getSelectionModel().selectFirst();

        Button triggerBtn = createStyledButton("🔥 TRIGGER ALERT", "#1a6cf7", "#2a7cff");
        Button massSimBtn = createStyledButton("🚨 MASS SIMULATION", "#ff6b00", "#ff8c00");
        Button resetBtn = createStyledButton("🔁 RESET", "#3a4a66", "#5a6b8a");
        Button pingBtn = createStyledButton("🛰 PING", "transparent", "#1a2744");
        pingBtn.setStyle(pingBtn.getStyle() + "-fx-border-color: " + BORDER_COLOR + ";");

        // Action Mappings
        triggerBtn.setOnAction(e -> handleTriggerAlert());
        massSimBtn.setOnAction(e -> { if (connectedServer != null) { try { connectedServer.triggerMassSimulation(); } catch (Exception ex) {} } });
        resetBtn.setOnAction(e -> { if (connectedServer != null) { try { connectedServer.resetSystem(); } catch (Exception ex) {} } });
        pingBtn.setOnAction(e -> handlePing());

        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS); 
        controls.getChildren().addAll(controlTitle, locationSelector, protocolSelector, spacer, triggerBtn, massSimBtn, resetBtn, pingBtn);
        return controls;
    }

    private Button createStyledButton(String text, String bgColor, String hoverColor) {
        Button btn = new Button(text);
        btn.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
        btn.setPadding(new Insets(10, 18, 10, 18));
        btn.setStyle("-fx-background-color: " + bgColor + "; -fx-text-fill: white; -fx-background-radius: 6px; -fx-cursor: hand;");
        btn.setOnMouseEntered(e -> {
            btn.setStyle("-fx-background-color: " + hoverColor + "; -fx-text-fill: white; -fx-background-radius: 6px; -fx-cursor: hand;");
            if(!bgColor.equals("transparent")) btn.setEffect(new DropShadow(15, Color.web(bgColor)));
        });
        btn.setOnMouseExited(e -> {
            btn.setStyle("-fx-background-color: " + bgColor + "; -fx-text-fill: white; -fx-background-radius: 6px; -fx-cursor: hand;");
            btn.setEffect(null);
        });
        return btn;
    }

    private HBox createHeader() { 
        HBox header = new HBox(20); header.setAlignment(Pos.CENTER_LEFT); header.setPadding(new Insets(10, 25, 10, 25)); header.setStyle("-fx-background-color: rgba(5,8,16,0.95); -fx-border-color: " + BORDER_COLOR + "; -fx-border-width: 0 0 1 0;"); 
        Label fireIcon = new Label("🔥"); fireIcon.setFont(Font.font("Segoe UI Emoji", 26)); fireIcon.setEffect(new DropShadow(20, Color.web(ACCENT_RED)));
        VBox brandBox = new VBox(2); Label brand = new Label("FIREGUARD DISTRIBUTED"); brand.setFont(Font.font("Segoe UI", FontWeight.BOLD, 18)); brand.setTextFill(Color.WHITE); Label subtext = new Label("JAVA RMI . GRPC . CORBA . RPC"); subtext.setFont(Font.font("Consolas", FontWeight.NORMAL, 10)); subtext.setTextFill(Color.web(TEXT_DIM)); brandBox.getChildren().addAll(brand, subtext); 
        Region spacer1 = new Region(); HBox.setHgrow(spacer1, Priority.ALWAYS); 
        Circle liveDot = new Circle(4, Color.web(ACCENT_GREEN)); FadeTransition blink = new FadeTransition(Duration.seconds(1), liveDot); blink.setFromValue(1.0); blink.setToValue(0.2); blink.setCycleCount(Animation.INDEFINITE); blink.setAutoReverse(true); blink.play();
        timeLabel = new Label("00:00:00"); timeLabel.setFont(Font.font("Consolas", 14)); timeLabel.setTextFill(Color.web(TEXT_DIM)); 
        serverStatusHeader = new Label("SYSTEM ONLINE"); serverStatusHeader.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12)); serverStatusHeader.setTextFill(Color.web(TEXT_DIM)); 
        Region spacer2 = new Region(); HBox.setHgrow(spacer2, Priority.ALWAYS); 
        Label simMode = new Label("RMI CONNECTED"); simMode.setTextFill(Color.web(ACCENT_GREEN)); simMode.setFont(Font.font("Consolas", FontWeight.BOLD, 12)); simMode.setStyle("-fx-border-color: " + ACCENT_GREEN + "; -fx-border-radius: 6px; -fx-padding: 4 10 4 10;");
        header.getChildren().addAll(fireIcon, brandBox, spacer1, liveDot, timeLabel, serverStatusHeader, spacer2, simMode); return header; 
    }
    
    private HBox createStatsPanel() { 
        HBox stats = new HBox(15); stats.setAlignment(Pos.CENTER); 
        HBox activeSensors = createStatCard("ACTIVE SENSORS", "6", ACCENT_CYAN); activeSensorsCount = (Text) activeSensors.lookup("#statCount"); 
        HBox connectedNodes = createStatCard("CONNECTED NODES", "6", ACCENT_GREEN); connectedNodesCount = (Text) connectedNodes.lookup("#statCount"); 
        VBox statusCard = new VBox(5); statusCard.setPadding(new Insets(15, 25, 15, 25)); statusCard.setStyle("-fx-background-color: " + BG_CARD + "; -fx-border-color: " + BORDER_COLOR + "; -fx-border-radius: 8px;"); 
        systemStatusLabel = new Label("🟢 NORMAL"); systemStatusLabel.setFont(Font.font("Segoe UI", FontWeight.BOLD, 22)); systemStatusLabel.setTextFill(Color.web(ACCENT_GREEN)); 
        statusCard.getChildren().add(systemStatusLabel); 
        stats.getChildren().addAll(activeSensors, createStatCard("ALERTS TODAY", "0", "#ff6b00"), connectedNodes, statusCard); 
        alertsTodayCount = (Text)((VBox)((HBox)stats.getChildren().get(1)).getChildren().get(0)).getChildren().get(1); 
        return stats; 
    }

    private HBox createMainPanel() { 
        HBox main = new HBox(15); VBox.setVgrow(main, Priority.ALWAYS); 
        VBox lP = new VBox(10); lP.setPadding(new Insets(20)); lP.setPrefWidth(320); lP.setStyle("-fx-background-color: " + BG_PANEL + "; -fx-border-color: " + BORDER_COLOR + "; -fx-border-radius: 8px;"); 
        sensorNodesList = new FlowPane(); sensorNodesList.setVgap(8); sensorNodesList.setHgap(8); 
        lP.getChildren().addAll(new Label("📡 Sensor Nodes"), sensorNodesList); ((Label)lP.getChildren().get(0)).setTextFill(Color.web(TEXT_DIM)); ((Label)lP.getChildren().get(0)).setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
        VBox rP = new VBox(10); rP.setPadding(new Insets(20)); VBox.setVgrow(rP, Priority.ALWAYS); rP.setStyle("-fx-background-color: " + BG_PANEL + "; -fx-border-color: " + BORDER_COLOR + "; -fx-border-radius: 8px;"); 
        buildingMapContent = new VBox(2); buildingMapContent.setStyle("-fx-background-color: " + BG_DEEP + "; -fx-border-color: " + BORDER_COLOR + "; -fx-border-radius: 8px; -fx-padding: 10;"); 
        VBox.setVgrow(buildingMapContent, Priority.ALWAYS); 
        rP.getChildren().addAll(new Label("🏢 Building Fire Map"), buildingMapContent); ((Label)rP.getChildren().get(0)).setTextFill(Color.web(TEXT_DIM)); ((Label)rP.getChildren().get(0)).setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
        main.getChildren().addAll(lP, rP); 
        return main; 
    }

    private HBox createStatCard(String title, String count, String countColor) { 
        HBox card = new HBox(15); card.setPadding(new Insets(15)); card.setPrefWidth(200); card.setStyle("-fx-background-color: " + BG_CARD + "; -fx-border-color: " + BORDER_COLOR + "; -fx-border-radius: 8px;"); 
        VBox content = new VBox(5); Label titleLabel = new Label(title); titleLabel.setFont(Font.font("Consolas", 10)); titleLabel.setTextFill(Color.web(TEXT_DIM)); 
        Text countText = new Text(count); countText.setId("statCount"); countText.setFont(Font.font("Segoe UI", FontWeight.BOLD, 30)); countText.setFill(Color.web(countColor)); 
        content.getChildren().addAll(titleLabel, countText); card.getChildren().add(content); 
        return card; 
    }

    private void addSensorNode(String name, String floor, String statusColor, boolean isFire) { 
        VBox sensorNode = new VBox(6); sensorNode.setPadding(new Insets(10)); sensorNode.setPrefWidth(135); sensorNode.setStyle("-fx-background-color: " + BG_CARD + "; -fx-border-color: " + (isFire ? ACCENT_RED : BORDER_COLOR) + "; -fx-border-radius: 8px;"); 
        if(isFire) sensorNode.setEffect(new DropShadow(15, Color.web(ACCENT_RED))); 
        Label sensorIcon = new Label(isFire ? "🔥" : "📡"); sensorIcon.setFont(Font.font("Segoe UI Emoji", 14)); Label nodeName = new Label(name); nodeName.setFont(Font.font("Consolas", FontWeight.BOLD, 10)); nodeName.setTextFill(Color.WHITE); 
        HBox tR = new HBox(5); tR.setAlignment(Pos.CENTER_LEFT); tR.getChildren().addAll(sensorIcon, nodeName); 
        Label floorText = new Label(floor); floorText.setFont(Font.font("Segoe UI", 11)); floorText.setTextFill(Color.web(TEXT_PRIMARY)); 
        Label statusBadge = new Label(isFire ? "ALERT" : "ONLINE"); statusBadge.setFont(Font.font("Consolas", FontWeight.BOLD, 10)); statusBadge.setTextFill(Color.web(statusColor)); statusBadge.setStyle("-fx-background-color: " + (isFire ? "rgba(255,43,43,0.15)" : "rgba(0,230,118,0.12)") + "; -fx-background-radius: 4px; -fx-padding: 2 6 2 6;"); 
        sensorNode.getChildren().addAll(tR, floorText, statusBadge); sensorNodesList.getChildren().add(sensorNode); 
    }

    private void addMapFloor(String floor, String sensor, String statusColor) { 
        HBox floorRow = new HBox(15); floorRow.setPadding(new Insets(12, 20, 12, 20)); floorRow.setAlignment(Pos.CENTER_LEFT); floorRow.setStyle("-fx-background-color: " + BG_CARD + "; -fx-border-color: " + BORDER_COLOR + "; -fx-border-radius: 6px;"); 
        Label floorLabel = new Label(floor); floorLabel.setPrefWidth(180); floorLabel.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13)); floorLabel.setTextFill(Color.WHITE); 
        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS); 
        Label sensorLabel = new Label(sensor); sensorLabel.setFont(Font.font("Consolas", 11)); sensorLabel.setTextFill(Color.web(TEXT_DIM)); 
        Circle statusIndicator = new Circle(5); statusIndicator.setFill(Color.web(statusColor)); statusIndicator.setEffect(new DropShadow(10, Color.web(statusColor))); 
        floorRow.getChildren().addAll(floorLabel, spacer, sensorLabel, statusIndicator); buildingMapContent.getChildren().add(floorRow); 
    }

    private VBox createAlertModal() { 
        VBox modalOverlay = new VBox(20); modalOverlay.setStyle("-fx-background-color: rgba(0, 0, 0, 0.85);"); modalOverlay.setAlignment(Pos.CENTER); 
        VBox modalBox = new VBox(20); modalBox.setPadding(new Insets(40)); modalBox.setMaxWidth(480); modalBox.setAlignment(Pos.CENTER); modalBox.setStyle("-fx-background-color: " + BG_CARD + "; -fx-border-color: " + ACCENT_RED + "; -fx-border-radius: 16px; -fx-border-width: 2px;"); modalBox.setEffect(new DropShadow(40, Color.web(ACCENT_RED))); 
        Label fireIcon = new Label("🔥"); fireIcon.setFont(Font.font("Segoe UI Emoji", 64)); 
        Label alertTitle = new Label("FIRE ALERT!"); alertTitle.setFont(Font.font("Segoe UI", FontWeight.BOLD, 32)); alertTitle.setTextFill(Color.web(ACCENT_RED)); 
        lastAlertText = new Text("N/A"); lastAlertText.setFont(Font.font("Segoe UI", FontWeight.BOLD, 22)); lastAlertText.setFill(Color.WHITE); 
        protocolUsedText = new Text("Routed via: Unknown"); protocolUsedText.setFont(Font.font("Consolas", 14)); protocolUsedText.setFill(Color.web(TEXT_DIM)); 
        Button ackBtn = createStyledButton("✓ ACKNOWLEDGE ALARM", ACCENT_RED, "#cc1a1a"); ackBtn.setPrefWidth(300); ackBtn.setOnAction(e -> alertModalPane.setVisible(false)); 
        modalBox.getChildren().addAll(fireIcon, alertTitle, lastAlertText, protocolUsedText, ackBtn); modalOverlay.getChildren().add(modalBox); 
        return modalOverlay; 
    }

    public static void main(String[] args) { launch(args); }
}