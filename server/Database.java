import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

// Owner: Hamza
// All SQLite access. No other class writes SQL. Use PreparedStatement (never string-concatenate values).
public class Database {
    private final Connection conn;

    public Database(String file) throws SQLException {
        conn = DriverManager.getConnection("jdbc:sqlite:" + file);
        // TODO: create the 3 tables IF NOT EXISTS (README section 5.1):
        //   users(username TEXT PRIMARY KEY, password TEXT)
        //   messages(seq INTEGER PRIMARY KEY AUTOINCREMENT, msg_id TEXT UNIQUE, sender TEXT, recipient TEXT, text TEXT, sent_at INTEGER)
        //   group_members(group_name TEXT, username TEXT, PRIMARY KEY(group_name, username))
    }

    /** false if the username already exists. */
    public boolean insertUser(String user, String password) {
        return false; // TODO
    }

    /** null if no such user. */
    public String getPassword(String user) {
        return null; // TODO
    }

    public List<String> allUsers() {
        return new ArrayList<>(); // TODO
    }

    /** Inserts once. If msg_id already exists, returns the stored row with isNew = false. */
    public Message insertMessage(String msgId, String from, String to, String text, long time) {
        return null; // TODO
    }

    /** Messages with seq > sinceSeq that user sent, received, or that went to one of user's groups. ORDER BY seq. */
    public List<Message> messagesFor(String user, long sinceSeq) {
        return new ArrayList<>(); // TODO
    }

    public void addGroupMember(String group, String user) {
        // TODO
    }

    public List<String> groupMembers(String group) {
        return new ArrayList<>(); // TODO
    }

    public List<String> groupsOf(String user) {
        return new ArrayList<>(); // TODO
    }
}
