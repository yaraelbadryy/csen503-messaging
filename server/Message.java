// Owner: Hamza
// One stored chat message (one row of the messages table).
public class Message {
    public final long seq;        // server sequence number (DB primary key), increases with every new message
    public final String msgId;    // unique id chosen by the sender's client (used to drop duplicates)
    public final String from;
    public final String to;       // a username, or a group name starting with '#'
    public final long time;       // server time in ms when first stored
    public final String text;
    public final boolean isNew;   // false when this msgId was already stored (a resend)

    public Message(long seq, String msgId, String from, String to, long time, String text, boolean isNew) {
        this.seq = seq;
        this.msgId = msgId;
        this.from = from;
        this.to = to;
        this.time = time;
        this.text = text;
        this.isNew = isNew;
    }

    /** Wire format used by BOTH protocols: MSG|seq|msgId|from|to|time|text */
    public String toLine() {
               // Text goes LAST so it may contain '|' without breaking the format
        return "MSG|" + seq + "|" + msgId + "|" + from + "|" + to + "|" + time + "|" + text;
    }
}
