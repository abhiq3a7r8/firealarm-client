package shared;
import java.rmi.Remote;
import java.rmi.RemoteException;

public interface AlarmCallback extends Remote {
    void onFireAlert(String sensorId, String location, String protocol) throws RemoteException;
    void onSystemReset() throws RemoteException;
}