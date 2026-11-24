// Owner: Seif
// Entry point: opens the database, starts both protocol servers and the metrics printer.
// Run from the repo root (so the HTTP server finds the client/ folder).
public class Main {
    public static final int HTTP_PORT = 8080; // web page + Protocol 2 (HTTP)
    public static final int WS_PORT = 8081;   // Protocol 1 (custom over WebSocket)

    public static void main(String[] args) throws Exception {
        // TODO 1: Database db = new Database("chat.db");
        // TODO 2: ChatService chat = new ChatService(db);
        // TODO 3: Metrics metrics = new Metrics(); metrics.start();
        // TODO 4: new HttpApi(HTTP_PORT, chat, metrics).start();
        // TODO 5: new WsServer(WS_PORT, chat, metrics).start();
        // TODO 6: print the laptop's Wi-Fi IP so phones know to open http://<ip>:8080
        //         (hint: loop over NetworkInterface.getNetworkInterfaces(), print IPv4 addresses that are not loopback)
    }
}
