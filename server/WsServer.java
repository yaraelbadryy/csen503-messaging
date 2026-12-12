import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

// Owner: Seif
// Protocol 1: our custom text protocol, carried over WebSocket (one persistent TCP connection per phone).
// Exact message formats: TEAM_CONTRACT.md section 5. Text is always the LAST field, so split with a limit.
public class WsServer extends WebSocketServer {
    private final ChatService chat;
    private final Metrics metrics;
    private final Map<WebSocket, String> userOf = new ConcurrentHashMap<>();         // socket -> logged-in user
    private final Map<String, Set<WebSocket>> socketsOf = new ConcurrentHashMap<>(); // user -> open sockets (a user may use 2 devices)

    public WsServer(int port, ChatService chat, Metrics metrics) {
        super(new InetSocketAddress(port));
        this.chat = chat;
        this.metrics = metrics;
        setConnectionLostTimeout(10); // heartbeat: ping every 10 s, drop phones that stop answering
        setReuseAddr(true);           // quick restart: reuse port 8081 even while old connections are still closing (TCP TIME_WAIT)
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        metrics.connectionOpened(); // statistics: one more active connection
        System.out.println("Phone connected: " + conn.getRemoteSocketAddress());
    }

    @Override
    public void onMessage(WebSocket conn, String line) {
        metrics.messageIn(line.getBytes(StandardCharsets.UTF_8).length); // count bytes received
        String user = userOf.get(conn);           // who is on this socket (null = not logged in yet)
        String type = line.split("\\|", 2)[0];    // the command word before the first '|'
        try {
            switch (type) {
                case "REGISTER" -> {               // REGISTER|user|password
                    String[] p = split(line, 3);
                    handleRegister(conn, p[1], p[2]);
                }
                case "LOGIN" -> {                  // LOGIN|user|password|lastSeq
                    String[] p = split(line, 4);
                    handleLogin(conn, p[1], p[2], Long.parseLong(p[3]));
                }
                case "MSG" -> {                    // MSG|msgId|to|text
                    if (user == null) { send(conn, "ERROR|login first"); return; }
                    String[] p = split(line, 4);
                    handleMsg(conn, user, p[1], p[2], p[3]);
                }
                case "GROUP" -> {                  // GROUP|#name|user1,user2
                    if (user == null) { send(conn, "ERROR|login first"); return; }
                    String[] p = split(line, 3);
                    handleGroup(user, p[1], p[2], conn);
                }
                default -> send(conn, "ERROR|unknown command " + type);
            }
        } catch (IllegalArgumentException e) {     // too few fields, or lastSeq is not a number
            send(conn, "ERROR|bad format: " + line);
        }
    }

    /** REGISTER: create the account, or explain why not. */
    private void handleRegister(WebSocket conn, String user, String pass) {
        if (chat.register(user, pass)) send(conn, "REGISTER_OK");
        else send(conn, "ERROR|name taken or invalid");
    }

    /** LOGIN: check the password, remember this socket, then send everything the phone missed (offline sync). */
    private void handleLogin(WebSocket conn, String user, String pass, long lastSeq) {
        if (!chat.login(user, pass)) {
            send(conn, "ERROR|wrong username or password");
            return;
        }
        forget(conn); // in case this socket was logged in as someone else before
        userOf.put(conn, user);
        socketsOf.compute(user, (u, set) -> {      // compute = atomic for this key, safe with other threads
            if (set == null) set = ConcurrentHashMap.newKeySet();
            set.add(conn);
            return set;
        });
        // registered BEFORE sending history: a message arriving right now is delivered live, never lost
        send(conn, "LOGIN_OK|" + String.join(",", chat.allUsers()) + "|" + String.join(",", chat.groupsOf(user)));
        for (Message m : chat.history(user, lastSeq)) {
            send(conn, m.toLine());                // every message with seq > lastSeq, oldest first
        }
    }

    /** MSG: save once, ACK the sender, deliver to every recipient's open sockets. */
    private void handleMsg(WebSocket conn, String from, String msgId, String to, String text) {
        Message m = chat.store(msgId, from, to, text); // a resent msgId returns the saved copy (isNew = false)
        send(conn, "ACK|" + msgId + "|" + m.seq);      // always ACK, even a duplicate, so the phone stops resending
        if (!m.isNew) return;                          // already delivered the first time: no duplicates
        deliver(chat.recipients(m), m.toLine());       // recipients come with the sender last
    }

    /** GROUP: create the group, then tell every online member right away (offline members get it in LOGIN_OK). */
    private void handleGroup(String creator, String name, String members, WebSocket conn) {
        Set<String> all = new LinkedHashSet<>();       // keeps order, drops repeats
        all.add(creator);                              // the creator is always a member
        for (String m : members.split(",")) {
            if (!m.isEmpty()) all.add(m);
        }
        List<String> others = new ArrayList<>(all);
        others.remove(creator);
        if (!chat.createGroup(name, creator, others)) {
            send(conn, "ERROR|group name taken or invalid");
            return;
        }
        List<String> real = chat.membersOf(name);      // the members as actually saved (unknown names skipped)
        deliver(real, "GROUP_OK|" + name + "|" + String.join(",", real));
    }

    /** Sends one line to every open socket of every listed user (offline users get it later via LOGIN sync).
     *  Public so HttpApi can push messages sent with Way 2 to users connected with Way 1. */
    public void deliver(List<String> users, String line) {
        for (String u : users) {
            for (WebSocket s : socketsOf.getOrDefault(u, Set.of())) {
                send(s, line);
            }
        }
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        try {
            forget(conn);                 // stop delivering to this socket
            metrics.connectionClosed();   // statistics: one less active connection
            System.out.println("Phone disconnected (code " + code + ")");
        } catch (Exception e) {
            // nothing here may stop the server: the other phones must keep working
            System.out.println("Error while closing a socket: " + e);
        }
    }

    /** Removes a socket from both maps (used on close and before a new login on the same socket). */
    private void forget(WebSocket conn) {
        String user = userOf.remove(conn);
        if (user == null) return;         // this socket never logged in
        socketsOf.computeIfPresent(user, (u, set) -> {
            set.remove(conn);
            return set.isEmpty() ? null : set; // returning null removes the user's entry
        });
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        // only print: a problem with one phone must never stop the server
        System.out.println("WebSocket error"
                + (conn != null ? " from " + conn.getRemoteSocketAddress() : "") + ": " + ex);
        ex.printStackTrace();
    }

    @Override
    public void onStart() {
        System.out.println("WebSocket server listening on port " + getPort());
    }

    /** Splits a line into exactly n fields; the last field keeps any '|' inside it (the chat text). */
    private static String[] split(String line, int n) {
        String[] p = line.split("\\|", n);
        if (p.length != n) throw new IllegalArgumentException("expected " + n + " fields");
        return p;
    }

    /** Sends one line to one socket. A closed socket must not throw into the caller. */
    private void send(WebSocket conn, String line) {
        try {
            conn.send(line);                                                  // push the line to that phone
            metrics.messageOut(line.getBytes(StandardCharsets.UTF_8).length); // count bytes sent
        } catch (Exception e) {
            // socket already closed: ignore it, the other phones must keep working
        }
    }
}
