package client;
import shared.FireAlarmService;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Scanner;

public class SensorClient {
    public static void main(String[] args) {
        try {
            Registry registry = LocateRegistry.getRegistry("localhost", 1099);
            FireAlarmService server = null;
            
            try {
                server = (FireAlarmService) registry.lookup("MainServer");
                System.out.println("✅ Connected to Main Server.");
            } catch (Exception e) {
                System.out.println("⚠️ Main Server is DOWN! Switching to Backup Server...");
                server = (FireAlarmService) registry.lookup("BackupServer");
                System.out.println("✅ Connected to Backup Server.");
            }

            Scanner scanner = new Scanner(System.in);
            System.out.println("🌡 Sensor Active. Press ENTER to simulate a fire...");
            scanner.nextLine();
            
            server.triggerAlarm("SENSOR-001", "Floor 1 - Reception", "Java RMI (Terminal)");
            System.out.println("🚨 Alarm Signal Sent to Server!");

        } catch (Exception e) {
            System.out.println("❌ Critical Failure: All servers are down!");
        }
    }
}