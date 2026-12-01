import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

// Owner: Hamza
// Protocol 2: HTTP request/response. The client PULLS new messages by polling /poll.
// Also serves the web client files from the client/ folder.
// Exact formats: README section 4.2. Every request body is one line of '|'-separated fields.
public class HttpApi {
    private final HttpServer server;
    private final ChatService chat;
    private final Metrics metrics;

    public HttpApi(int port, ChatService chat, Metrics metrics) throws IOException {
        this.chat = chat;
        this.metrics = metrics;
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newFixedThreadPool(8)); // handle several phones at the same time
        // TODO: server.createContext("/", this::serveFile);
        // TODO: server.createContext("/register", ...);  body user|password          -> 200 REGISTER_OK | 409 ERROR|...
        // TODO: server.createContext("/login", ...);     body user|password          -> 200 LOGIN_OK|users|groups | 401 ERROR|...
        // TODO: server.createContext("/send", ...);      body user|password|msgId|to|text  -> 200 ACK|msgId|seq
        // TODO: server.createContext("/group", ...);     body user|password|#name|members  -> 200 GROUP_OK|#name|members
        // TODO: server.createContext("/poll", ...);      body user|password|sinceSeq -> 200, one MSG line per message, '\n' between
    }

    public void start() {
        server.start();
        System.out.println("HTTP server listening on port " + server.getAddress().getPort());
    }

    // TODO: private void serveFile(HttpExchange ex)  -> "/" means client/index.html; set Content-Type
    //       (.html text/html, .js application/javascript, .css text/css); 404 if missing

    // Reads the whole request body as text, and counts it for the server metrics
    private String readBody(HttpExchange ex) throws IOException {
        byte[] bytes = ex.getRequestBody().readAllBytes(); // the raw bytes the phone sent
        metrics.httpRequest();                             // +1 request for the stats
        metrics.messageIn(bytes.length);                   // +this many bytes received
        return new String(bytes, StandardCharsets.UTF_8);  // bytes -> text
    }

    // TODO: private void reply(HttpExchange ex, int status, String body)  -> send UTF-8 text; metrics.messageOut(bytes)
}
