import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

public class Main {
    public static final int HTTP_PORT = 8080;
    public static final int WS_PORT = 8081;

    public static void main(String[] args) throws Exception {
        Database db = new Database("chat.db");
        ChatService chat = new ChatService(db);
        Metrics metrics = new Metrics();    
        metrics.start();                            

        new HttpApi(HTTP_PORT, chat, metrics).start();
        new WsServer(WS_PORT, chat, metrics).start();
        printLaptopIps(); 
    }
    private static void printLaptopIps() throws Exception {
        System.out.println("Phones should open one of these:");
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp() || ni.isLoopback()) continue;
            for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                if (addr instanceof Inet4Address) {
                    System.out.println("  http://" + addr.getHostAddress() + ":" + HTTP_PORT
                            + "   (" + ni.getDisplayName() + ")");
                }
            }
        }
    }
}
