// Owner: Seif
// Entry point: opens the database, starts both protocol servers and the metrics printer.
// Run from the repo root (so the HTTP server finds the client/ folder).
public class Main {
    public static final int HTTP_PORT = 8080; // web page + Protocol 2 (HTTP)
    public static final int WS_PORT = 8081;   // Protocol 1 (custom over WebSocket)

    public static void main(String[] args) throws Exception {
        Database db = new Database("chat.db");      // open (or create) the database file
        ChatService chat = new ChatService(db);     // chat logic, uses the database
        Metrics metrics = new Metrics();            // server statistics
        metrics.start();                            // print stats every 5 seconds

        new HttpApi(HTTP_PORT, chat, metrics).start(); // Way 2 + web page on port 8080
        new WsServer(WS_PORT, chat, metrics).start();  // Way 1 on port 8081
        // TODO 6: print the laptop's Wi-Fi IP so phones know to open http://<ip>:8080
        //         (hint: loop over NetworkInterface.getNetworkInterfaces(), print IPv4 addresses that are not loopback)
    }
}
