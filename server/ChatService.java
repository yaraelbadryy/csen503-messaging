import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

// Owner: Hamza
// Core chat logic, shared by BOTH protocols (WsServer and HttpApi). Protocol classes never touch the database directly.
// Every public method is synchronized because both servers call it from several threads.
public class ChatService {
    private final Database db;

    public ChatService(Database db) {
        this.db = db;
    }

    // false if the name is taken or invalid (empty, or contains '|' ',' '#' or a
    // space).
    public synchronized boolean register(String user, String pass) {
        if (user.isEmpty() || user.contains("|") || user.contains(",") || user.contains("#") || user.contains(" ")) {
            return false;
        }
        if (pass.isEmpty() || pass.contains("|")) {
            return false;
        }
        return db.insertUser(user, hash(user, pass));
    }

    // true only if the user exists AND the password matches
    public synchronized boolean login(String user, String pass) {
        String saved = db.getPassword(user);
        return saved != null && saved.equals(hash(user, pass));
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

    // Every message user may see with seq > sinceSeq, oldest first. Used for
    // offline sync and full history.
    public synchronized List<Message> history(String user, long sinceSeq) {
        return db.messagesFor(user, sinceSeq);
    }

    // Users who must receive m: the recipient, or every member of the group; no
    // repeats; the SENDER LAST(the sender gets its own copy for multi-device sync,
    // and the latency test relies on it arriving last).
    public synchronized List<String> recipients(Message m) {
                List<String> list = new ArrayList<>();
        if (m.to.startsWith("#")) {
            list.addAll(db.groupMembers(m.to)); // group: every member (no repeats: PRIMARY KEY)
        } else {
            list.add(m.to);                     // one-to-one: just that person
        }
        list.remove(m.from); // take the sender out, wherever they are in the list...
        list.add(m.from);    // ...and put them back at the end, exactly once
        return list;
    }

    // The members of a group, exactly as saved (used to tell every member about a new group)
    public synchronized List<String> membersOf(String group) {
        return db.groupMembers(group);
    }

    // Group names start with '#'; the creator is always a member; false if the name is invalid or taken
    public synchronized boolean createGroup(String name, String creator, List<String> members) {
        // Valid name: starts with '#', has a name after it, no characters that break
        // our format
        if (name.length() < 2 || !name.startsWith("#")
                || name.contains("|") || name.contains(",") || name.contains(" ")) {
            return false;
        }
        // A group exists once it has members, so any member means the name is taken
        if (!db.groupMembers(name).isEmpty()) {
            return false;
        }
        db.addGroupMember(name, creator); // the creator is always a member
        List<String> known = db.allUsers();
        for (String member : members) {
            for (String k : known) {
                // "ali" matches "Ali": phone keyboards often capitalise names; unknown names are skipped
                if (k.equalsIgnoreCase(member.trim())) {
                    db.addGroupMember(name, k); // save the name exactly as it was registered
                }
            }
        }
        return true;
    }

    // Password are never stored as plain text: we store a SHA-256 hash of
    // "user:password" and adding the username means 2 users with the same password
    // get different hashes.
    private static String hash(String user, String pass) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha.digest((user + ":" + pass).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest); // bytes -> readable hex text
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e); // can't happen: every Java has SHA-256
        }
    }
}
