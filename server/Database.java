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

    // Every registered username, alphabetical (sent to phones in LOGIN_OK)
    public List<String> allUsers() {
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

    // Turns the current row of a ResultSet into a Message object
    private Message toMessage(ResultSet rs, boolean isNew) throws SQLException {
        return new Message(rs.getLong("seq"), rs.getString("msg_id"), rs.getString("sender"),
                rs.getString("recipient"), rs.getLong("sent_at"), rs.getString("text"), isNew);
    }

    public Message insertMessage(String msgId, String from, String to, String text, long time) {
        // 1. Try to save it. msg_id is UNIQUE, so a resend of the same message fails
        // here.
        boolean isNew;
        String insert = "INSERT INTO messages(msg_id, sender, recipient, text, sent_at) VALUES(?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(insert)) {
            ps.setString(1, msgId);
            ps.setString(2, from);
            ps.setString(3, to);
            ps.setString(4, text);
            ps.setLong(5, time);
            ps.executeUpdate();
            isNew = true;
        } catch (SQLException e) {
            isNew = false; // already saved before: duplicate
        }

        // 2. Read the stored row back (to get its seq), whether it's new or a duplicate
        String select = "SELECT * FROM messages WHERE msg_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(select)) {
            ps.setString(1, msgId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return toMessage(rs, isNew);
                }
            }
        } catch (SQLException e) {
        }
        return null;
    }

    // Every message this user may see after sinceSeq, oldest first (offline sync +
    // full history)
    public List<Message> messagesFor(String user, long sinceSeq) {
        List<Message> list = new ArrayList<>();
        String sql = "SELECT * FROM messages WHERE seq > ? AND ("
                + "sender = ? OR recipient = ? "
                + "OR recipient IN (SELECT group_name FROM group_members WHERE username = ?)) "
                + "ORDER BY seq";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, sinceSeq); // seq > ?
            ps.setString(2, user); // sender = ?
            ps.setString(3, user); // recipient = ?
            ps.setString(4, user); // my groups
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(toMessage(rs, false)); // already stored, so not "new"
                }
            }
        } catch (SQLException e) {
        }
        return list;
    }

    // Adds one member to a group (a group exists once it has members)
    public void addGroupMember(String group, String user) {
        String sql = "INSERT INTO group_members(group_name, username) VALUES(?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, group);
            ps.setString(2, user);
            ps.executeUpdate();
        } catch (SQLException e) {
        }
    }

    // Display every member of one group
    public List<String> groupMembers(String group) {
        List<String> members = new ArrayList<>();
        String sql = "SELECT username FROM group_members WHERE group_name = ? ORDER BY username";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, group);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    members.add(rs.getString("username"));
                }
            }
        } catch (SQLException e) {
        }
        return members;
    }

    // Every group this user is a member of
    public List<String> groupsOf(String user) {
        List<String> groups = new ArrayList<>();
        String sql = "SELECT group_name FROM group_members WHERE username = ? ORDER BY group_name";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    groups.add(rs.getString("group_name"));
                }
            }
        } catch (SQLException e) {
        }
        return groups;
    }
}
