import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

// Owner: Hamza
// All SQLite access. No other class writes SQL. Use PreparedStatement (never string-concatenate values).
public class Database {
    private final Connection conn;

    public Database(String file) throws SQLException {
        conn = DriverManager.getConnection("jdbc:sqlite:" + file);
        // Create the 3 tables on first run; IF NOT EXISTS keeps old data after a
        // restart
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS users("
                    + "username TEXT PRIMARY KEY,password TEXT)");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS messages("
                    + "seq INTEGER PRIMARY KEY AUTOINCREMENT, msg_id  TEXT UNIQUE, "
                    + "sender TEXT, recipient TEXT, text TEXT, sent_at INTEGER)");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS group_members("
                    + "group_name TEXT, username TEXT, PRIMARY KEY(group_name, username))");
        }
    }

    // creates a user into the database
    public boolean insertUser(String user, String password) {
        String sql = "INSERT INTO users(username, password) VALUES(?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user); // fills the 1st ?
            ps.setString(2, password); // fills the 2nd ?
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false; // username is the PK, so a taken name fails here
        }
    }

    // Looks up a specific user's saved password
    public String getPassword(String user) {
        String sql = "SELECT password FROM users WHERE username = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user); // fills the ?
            try (ResultSet rs = ps.executeQuery()) { // executeQuery reads the rows
                if (rs.next()) { // a row was found so the user exists
                    return rs.getString("password");
                }
                return null; // no row, so that user doesn't exist
            }
        } catch (SQLException e) {
            return null;
        }
    }

    public List<String> allUsers() {
        // Every registered username, alphabetical (sent to phones in LOGIN_OK)
        List<String> users = new ArrayList<>();
        String sql = "SELECT username FROM users ORDER BY username";
        try (PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) { // one loop per row
                users.add(rs.getString("username"));
            }
        } catch (SQLException e) {
            // on error, return whatever we collected (empty list)
        }
        return users;
    }

    /**
     * Inserts once. If msg_id already exists, returns the stored row with isNew =
     * false.
     */
    public Message insertMessage(String msgId, String from, String to, String text, long time) {
        return null; // TODO
    }

    /**
     * Messages with seq > sinceSeq that user sent, received, or that went to one of
     * user's groups. ORDER BY seq.
     */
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
