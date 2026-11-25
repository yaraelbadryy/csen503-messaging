import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;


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
        activeConnections.incrementAndGet();
        totalConnections.incrementAndGet();
    }

    public void connectionClosed() {
        activeConnections.decrementAndGet();
    }

    public void messageIn(int bytes) {
        msgsIn.incrementAndGet();
        bytesIn.addAndGet(bytes);
    }

    public void messageOut(int bytes) {
        msgsOut.incrementAndGet();
        bytesOut.addAndGet(bytes);
    }

    public void httpRequest() {
        httpRequests.incrementAndGet();
    }

    /** Starts a background timer that prints one stats line every INTERVAL_SECONDS. */
    public void start() {
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        timer.scheduleAtFixedRate(this::printStats, INTERVAL_SECONDS, INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private void printStats() {
        double secs = INTERVAL_SECONDS;
        double msgsInPerSec  = msgsIn.getAndSet(0) / secs;
        double msgsOutPerSec = msgsOut.getAndSet(0) / secs;
        double kbInPerSec    = bytesIn.getAndSet(0) / 1024.0 / secs;
        double kbOutPerSec   = bytesOut.getAndSet(0) / 1024.0 / secs;
        double httpPerSec    = httpRequests.getAndSet(0) / secs;

        System.out.printf("[METRICS] connected=%d total=%d | msg/s in=%.1f out=%.1f | KB/s in=%.2f out=%.2f | HTTP req/s=%.1f%n",
                activeConnections.get(), totalConnections.get(),
                msgsInPerSec, msgsOutPerSec, kbInPerSec, kbOutPerSec, httpPerSec);
    }
}
