import java.util.ArrayList;
import java.util.List;

// Owner: Hamza
// Core chat logic, shared by BOTH protocols (WsServer and HttpApi). Protocol classes never touch the database directly.
// Every public method is synchronized because both servers call it from several threads.
public class ChatService {
    private final Database db;

    public ChatService(Database db) {
        this.db = db;
    }

    // false if the name is taken or invalid (empty, or contains '|' ',' '#' or a space). 
    public synchronized boolean register(String user, String pass) {
        return false; // TODO
    }

    // true only if the user exists AND the password matches
    public synchronized boolean login(String user, String pass) {
        String saved = db.getPassword(user);
        return saved != null && saved.equals(pass);
    }

    public synchronized List<String> allUsers() {
        return db.allUsers();
    }

    public synchronized List<String> groupsOf(String user) {
        return db.groupsOf(user);
    }

    // The server's clock sets the message time (phones' clocks may differ) 
    public synchronized Message store(String msgId, String from, String to, String text) {
        return db.insertMessage(msgId, from, to, text, System.currentTimeMillis());
    }

    // Every message user may see with seq > sinceSeq, oldest first. Used for offline sync and full history. 
    public synchronized List<Message> history(String user, long sinceSeq) {
        return db.messagesFor(user, sinceSeq);
    }

    //Users who must receive m: the recipient, or every member of the group; no repeats; the SENDER LAST(the sender gets its own copy for multi-device sync, and the latency test relies on it arriving last). 
    public synchronized List<String> recipients(Message m) {
        return new ArrayList<>(); // TODO
    }

    /** Group names start with '#'. The creator is always added as a member. false if the name exists or is invalid. */
    public synchronized boolean createGroup(String name, String creator, List<String> members) {
        return false; // TODO
    }
}
