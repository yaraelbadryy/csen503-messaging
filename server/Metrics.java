import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

// Owner: Mahmoud
// Live server statistics for monitoring and debugging, printed to the console every 5 seconds.
// Called from many threads, so every counter is an Atomic type.
public class Metrics {
    private static final int INTERVAL_SECONDS = 5;

    private final AtomicInteger activeConnections = new AtomicInteger(); // open WebSocket connections now
    private final AtomicLong totalConnections = new AtomicLong();        // since server start
    private final AtomicLong msgsIn = new AtomicLong();                  // this interval, reset after printing
    private final AtomicLong msgsOut = new AtomicLong();
    private final AtomicLong bytesIn = new AtomicLong();
    private final AtomicLong bytesOut = new AtomicLong();
    private final AtomicLong httpRequests = new AtomicLong();

    public void connectionOpened() {
        activeConnections.incrementAndGet(); // one more phone connected right now
        totalConnections.incrementAndGet();  // and one more in the all-time total
    }

    public void connectionClosed() {
        activeConnections.decrementAndGet(); // that phone left; the total stays the same
    }

    public void messageIn(int bytes) {
        // TODO
    }

    public void messageOut(int bytes) {
        // TODO
    }

    public void httpRequest() {
        // TODO
    }

    /** Starts a background timer that prints one stats line every INTERVAL_SECONDS. */
    public void start() {
        // TODO: ScheduledExecutorService, scheduleAtFixedRate(...):
        //   print active connections, total connections, msgs/s in and out, KB/s in and out, HTTP requests/s
        //   then reset the per-interval counters (getAndSet(0))
    }
}
