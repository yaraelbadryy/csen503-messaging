import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;

// Owner: Hamza
// Protocol 2: HTTP request/response. The client PULLS new messages by polling /poll.
// Also serves the web client files from the client/ folder.
// Exact formats: README section 4.2. Every request body is one line of '|'-separated fields.
public class HttpApi {
    private static final Path CLIENT_DIR = Path.of("client"); // web page files (server runs from the repo root)
    private final HttpServer server;
    private final ChatService chat;
    private final Metrics metrics;
    private final WsServer ws; // to push Way 2 messages to users connected with Way 1

    public HttpApi(int port, ChatService chat, Metrics metrics, WsServer ws) throws IOException {
        this.chat = chat;
        this.metrics = metrics;
        this.ws = ws;
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newFixedThreadPool(8)); // handle several phones at the same time
        server.createContext("/", this::serveFile); // everything else: web page files
        server.createContext("/register", this::register); // requests to /register run register()
        server.createContext("/login", this::login);
        server.createContext("/send", this::send);
        server.createContext("/group", this::group);
        server.createContext("/poll", this::poll);
    }

    public void start() {
        server.start();
        System.out.println("HTTP server listening on port " + server.getAddress().getPort());
    }

        // GET /, /app.js, /style.css ... : sends a file from the client/ folder to the phone's browser
    private void serveFile(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();                  // e.g. "/app.js"
        if (path.equals("/")) path = "/index.html";                  // the home page
        Path file = CLIENT_DIR.resolve(path.substring(1)).normalize(); // "client/app.js"
        // Only files inside client/ (blocks tricks like /../chat.db)
        if (!file.startsWith(CLIENT_DIR) || !Files.isRegularFile(file)) {
            reply(ex, 404, "ERROR|not found");
            return;
        }
        byte[] bytes = Files.readAllBytes(file);
        ex.getResponseHeaders().set("Content-Type", contentType(file.toString()));
        ex.getResponseHeaders().set("Cache-Control", "no-cache"); // phones always check for the newest page code
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    // Tells the browser what kind of file it is receiving
    private static String contentType(String name) {
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        return "application/octet-stream"; // anything else: plain bytes
    }

        // HTTP is stateless: the server remembers nobody, so every request repeats user|password
    private boolean loggedIn(HttpExchange ex, String user, String pass) throws IOException {
        if (chat.login(user, pass)) return true;
        reply(ex, 401, "ERROR|wrong username or password");
        return false;
    }

        // POST /poll   body: user|password|sinceSeq   ->  200 + one MSG line per new message
    // Each phone asks this every second: "anything after message number X?"
    private void poll(HttpExchange ex) throws IOException {
        String[] f = fields(ex, 3);                           // user, password, sinceSeq
        if (f == null || !loggedIn(ex, f[0], f[1])) return;
        long since;
        try {
            since = Long.parseLong(f[2].trim());              // "41" (text) -> 41 (number)
        } catch (NumberFormatException e) {
            reply(ex, 400, "ERROR|sinceSeq must be a number");
            return;
        }
        StringBuilder lines = new StringBuilder();
        for (Message m : chat.history(f[0], since)) {         // everything newer that this user may see
            lines.append(m.toLine()).append('\n');            // one MSG line per message
        }
        reply(ex, 200, lines.toString());                     // empty = nothing new
    }

        // POST /group   body: user|password|#name|member1,member2   ->  200 GROUP_OK|#name|members
    private void group(HttpExchange ex) throws IOException {
        String[] f = fields(ex, 4);                                // user, password, #name, members
        if (f == null || !loggedIn(ex, f[0], f[1])) return;
        List<String> members = Arrays.asList(f[3].split(","));    // "yara,seif" -> [yara, seif]
        if (chat.createGroup(f[2], f[0], members)) {               // creator = the checked user
            List<String> real = chat.membersOf(f[2]);              // members as actually saved
            String line = "GROUP_OK|" + f[2] + "|" + String.join(",", real);
            ws.deliver(real, line);                                // members on Way 1 see the group now
            reply(ex, 200, line);
        } else {
            reply(ex, 409, "ERROR|group name taken or invalid");
        }
    }

        // POST /send   body: user|password|msgId|to|text   ->  200 ACK|msgId|seq
    private void send(HttpExchange ex) throws IOException {
        String[] f = fields(ex, 5);                         // the text is the last field, so it may contain '|'
        if (f == null || !loggedIn(ex, f[0], f[1])) return;
        Message m = chat.store(f[2], f[0], f[3], f[4]);     // msgId, from = the checked user, to, text
        if (m == null) {
            reply(ex, 500, "ERROR|could not save message"); // database problem on our side
            return;
        }
        // Always ACK, even for a duplicate resend; Way 2 users get it on their next /poll
        reply(ex, 200, "ACK|" + m.msgId + "|" + m.seq);
        if (m.isNew) ws.deliver(chat.recipients(m), m.toLine()); // Way 1 users get it instantly (pushed)
    }

    // POST /login   body: user|password   ->  200 LOGIN_OK|all users|my groups  or  401
    private void login(HttpExchange ex) throws IOException {
        String[] f = fields(ex, 2);                       // f[0] = user, f[1] = password
        if (f == null || !loggedIn(ex, f[0], f[1])) return; // bad request or wrong password: already replied
        reply(ex, 200, "LOGIN_OK|" + String.join(",", chat.allUsers())
                + "|" + String.join(",", chat.groupsOf(f[0])));
    }

    // POST /register   body: user|password   ->  200 REGISTER_OK  or  409 ERROR|...
    private void register(HttpExchange ex) throws IOException {
        String[] f = fields(ex, 2);   // f[0] = user, f[1] = password
        if (f == null) return;        // bad request: fields() already replied
        if (chat.register(f[0], f[1])) {
            reply(ex, 200, "REGISTER_OK");
        } else {
            reply(ex, 409, "ERROR|name taken or invalid");
        }
    }

    // Reads a POST body and splits it into exactly n fields (the last field keeps any '|').
    // If the request is wrong, it replies with an error itself and returns null.
    private String[] fields(HttpExchange ex, int n) throws IOException {
        if (!ex.getRequestMethod().equals("POST")) {   // our chat requests are always POST
            reply(ex, 405, "ERROR|use POST");
            return null;
        }
        String[] f = readBody(ex).split("\\|", n);     // split on '|' into at most n parts
        if (f.length != n) {                           // too few parts: not our format
            reply(ex, 400, "ERROR|bad request");
            return null;
        }
        return f;
    }

    // Reads the whole request body as text, and counts it for the server metrics
    private String readBody(HttpExchange ex) throws IOException {
        byte[] bytes = ex.getRequestBody().readAllBytes(); // the raw bytes the phone sent
        metrics.httpRequest();                             // +1 request for the stats
        metrics.messageIn(bytes.length);                   // +this many bytes received
        return new String(bytes, StandardCharsets.UTF_8);  // bytes -> text
    }

    // Sends one text reply with an HTTP status code (200, 401, 409...), and counts it for the metrics
    private void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);                   // text -> bytes
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8"); // a header line
        ex.sendResponseHeaders(status, bytes.length);                            // status line + headers
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);                                                    // then the body
        }
        metrics.messageOut(bytes.length);                                        // +bytes sent, for the stats
    }
}
