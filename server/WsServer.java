import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Owner: Seif
// Protocol 1: our custom text protocol, carried over WebSocket (one persistent TCP connection per phone).
// Exact message formats: README section 4.1. Text is always the LAST field, so split with a limit.
public class WsServer extends WebSocketServer {
    private final ChatService chat;
    private final Metrics metrics;
    private final Map<WebSocket, String> userOf = new ConcurrentHashMap<>();         // socket -> logged-in user
    private final Map<String, Set<WebSocket>> socketsOf = new ConcurrentHashMap<>(); // user -> open sockets (a user may use 2 devices)

    public WsServer(int port, ChatService chat, Metrics metrics) {
        super(new InetSocketAddress(port));
        this.chat = chat;
        this.metrics = metrics;
        // TODO: setConnectionLostTimeout(10); // ping/pong heartbeat: detects phones that vanish without closing (airplane mode)
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        // TODO: metrics.connectionOpened();
    }

    @Override
    public void onMessage(WebSocket conn, String line) {
        // TODO: metrics.messageIn(bytes of line)
        // TODO: look at the type before the first '|', then split with the right limit:
        //   REGISTER|user|password          -> chat.register -> REGISTER_OK or ERROR|...
        //   LOGIN|user|password|lastSeq     -> handleLogin
        //   MSG|msgId|to|text               -> handleMsg   (sender = userOf.get(conn), never trust a "from" field)
        //   GROUP|#name|member1,member2     -> chat.createGroup -> GROUP_OK|#name|members or ERROR|...
        //   anything else, or MSG/GROUP before LOGIN -> ERROR|...
    }

    // TODO: handleLogin(conn, user, pass, lastSeq):
    //   check chat.login; remember conn in userOf + socketsOf;
    //   send LOGIN_OK|<all users csv>|<my groups csv>;
    //   then send every missed message: for m in chat.history(user, lastSeq) -> send(conn, m.toLine())

    // TODO: handleMsg(conn, msgId, to, text):
    //   Message m = chat.store(msgId, from, to, text);
    //   send(conn, "ACK|" + msgId + "|" + m.seq);          // always ACK, even for a duplicate resend
    //   if (m.isNew) for each user in chat.recipients(m) -> for each of their sockets -> send(socket, m.toLine())

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        // TODO: remove conn from userOf and from its user's set in socketsOf; metrics.connectionClosed();
        //       nothing here may throw: other clients must keep working
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        // TODO: print the error only; never stop the server because of one client
    }

    @Override
    public void onStart() {
        System.out.println("WebSocket server listening on port " + getPort());
    }

    /** Sends one line to one socket. A closed socket must not throw into the caller. */
    private void send(WebSocket conn, String line) {
        // TODO: try { conn.send(line); metrics.messageOut(bytes); } catch (Exception e) { /* socket already closed: ignore */ }
    }
}
