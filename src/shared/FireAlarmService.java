package shared;
import java.rmi.Remote;
import java.rmi.RemoteException;

public interface FireAlarmService extends Remote {
    void triggerAlarm(String sensorId, String location, String protocol) throws RemoteException;
    void triggerMassSimulation() throws RemoteException;
    void resetSystem() throws RemoteException;
    void registerDashboard(AlarmCallback dashboard) throws RemoteException;
    boolean heartbeat() throws RemoteException;
}