import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

// Owner: Seif
// Entry point: opens the database, starts both protocol servers and the metrics printer.
// Run from the repo root (so the HTTP server finds the client/ folder).
public class Main {
    public static final int HTTP_PORT = 8080; // web page + Protocol 2 (HTTP)
    public static final int WS_PORT = 8081;   // Protocol 1 (custom over WebSocket)

    public static void main(String[] args) throws Exception {
        Database db = new Database("chat.db");   // open (or create) the database file
        ChatService chat = new ChatService(db);  // chat logic, shared by both protocols
        Metrics metrics = new Metrics();         // server statistics
        metrics.start();                         // print stats every 5 seconds

        WsServer ws = new WsServer(WS_PORT, chat, metrics);  // Way 1 on port 8081
        new HttpApi(HTTP_PORT, chat, metrics, ws).start();   // Way 2 + web page on port 8080 (pushes to Way 1 users via ws)
        ws.start();
        printLaptopIps();                              // show the address phones must open
    }

    /** Prints every IPv4 address of this laptop, so the phones know which address to open. */
    private static void printLaptopIps() throws Exception {
        System.out.println("Phones should open one of these:");
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp() || ni.isLoopback()) continue; // skip switched-off cards and 127.0.0.1
            for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                if (addr instanceof Inet4Address) {      // IPv4 only (easy to type on a phone)
                    System.out.println("  http://" + addr.getHostAddress() + ":" + HTTP_PORT
                            + "   (" + ni.getDisplayName() + ")");
                }
            }
        }
    }
}
