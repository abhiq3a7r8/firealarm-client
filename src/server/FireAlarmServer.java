package server;
import shared.AlarmCallback;
import shared.FireAlarmService;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.List;

public class FireAlarmServer extends UnicastRemoteObject implements FireAlarmService {
    private List<AlarmCallback> dashboards = new ArrayList<>();
    private String serverName;

    public FireAlarmServer(String name) throws RemoteException {
        super();
        this.serverName = name;
    }

    @Override
    public synchronized void triggerAlarm(String sensorId, String location, String protocol) throws RemoteException {
        System.out.println("\n[" + serverName + "] 📥 Incoming Request via: " + protocol);
        
        // --- 🧠 Simulation Engine ---
        String backendLog = "";
        try {
            if (protocol.contains("gRPC")) {
                backendLog = "[gRPC-Sim] Binary Protobuf decoded. Ultra-low latency.";
                Thread.sleep(15);
            } else if (protocol.contains("CORBA")) {
                backendLog = "[CORBA-Sim] ORB legacy translation complete. High overhead.";
                Thread.sleep(800);
            } else if (protocol.contains("Java RMI")) {
                backendLog = "[RMI] Native Java Object Deserialized.";
                Thread.sleep(120);
            } else {
                backendLog = "[RPC] Standard procedure call executed.";
                Thread.sleep(150); 
            }
        } catch (InterruptedException e) {}

        System.out.println("[" + serverName + "] " + backendLog);
        System.out.println("[" + serverName + "] 🔥 FIRE DETECTED: " + sensorId + " at " + location);
        
        for (AlarmCallback dashboard : dashboards) {
            try { 
                dashboard.onFireAlert(sensorId, location, protocol); 
            } catch (RemoteException e) {}
        }
    }

    @Override
    public synchronized void triggerMassSimulation() throws RemoteException {
        System.out.println("[" + serverName + "] 🚨 INITIATING MASS SIMULATION!");
        triggerAlarm("SENSOR-002", "Floor 2 - Server Room", "Java RMI (Native)");
        triggerAlarm("SENSOR-004", "Floor 3B - Chemistry Lab", "Java RMI (Native)");
        triggerAlarm("SENSOR-006", "Basement - Main Server Room", "Java RMI (Native)");
    }

    @Override
    public synchronized void resetSystem() throws RemoteException {
        System.out.println("[" + serverName + "] 🔁 SYSTEM RESET.");
        for (AlarmCallback dashboard : dashboards) {
            try { dashboard.onSystemReset(); } catch (RemoteException e) {}
        }
    }

    @Override
    public synchronized void registerDashboard(AlarmCallback dashboard) throws RemoteException {
        dashboards.add(dashboard);
        System.out.println("[" + serverName + "] 💻 New Dashboard Connected!");
    }

    @Override
    public boolean heartbeat() throws RemoteException { return true; }

    public static void main(String[] args) {
        try {
            boolean isBackup = args.length > 0 && args[0].equalsIgnoreCase("backup");
            String serviceName = isBackup ? "BackupServer" : "MainServer";
            try { LocateRegistry.createRegistry(1099); } catch (Exception e) {}
            Registry registry = LocateRegistry.getRegistry();
            registry.rebind(serviceName, new FireAlarmServer(serviceName));
            System.out.println("✅ " + serviceName + " is running and ready!");
        } catch (Exception e) {}
    }
}