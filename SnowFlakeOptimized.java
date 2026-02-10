import java.util.concurrent.atomic.AtomicLong;

/**
 * Optimized Twitter Snowflake distributed ID generator.
 *
 * Five concrete improvements over the beyondfengyu/SnowFlake original:
 *
 *  OPT-1  Updated epoch to 2024-01-01T00:00:00Z.
 *         The original Nov-2016 epoch leaves ~60 years of timestamp headroom.
 *         Resetting to 2024 restores the full ~69-year window (valid to ~2093).
 *
 *  OPT-2  Pre-computed nodeId at construction time.
 *         (datacenterId << DATACENTER_LEFT) | (machineId << MACHINE_LEFT) is
 *         constant per instance — computing it once eliminates two shifts and
 *         one OR on every nextId() hot path.
 *
 *  OPT-3  Lock-free CAS via AtomicLong instead of synchronized.
 *         State is packed as: bits[63..12] = timestamp offset, bits[11..0] = sequence.
 *         A single compareAndSet replaces the heavyweight monitor lock, allowing
 *         multiple threads to make progress without serialising on the same mutex.
 *
 *  OPT-4  Clock-regression tolerance up to MAX_BACKWARD_MS (default 5 ms).
 *         NTP adjustments can push the clock backward by a small amount.
 *         Rather than throwing immediately, we spin-wait until the clock
 *         catches up. Drift beyond the tolerance still throws.
 *
 *  OPT-5  Thread.onSpinWait() hint in all busy-wait loops.
 *         On x86 this emits a PAUSE instruction, reducing memory-bus pressure
 *         and power consumption during spins without changing observable behaviour.
 *
 *  OPT-6  Batch generation via nextIds(int count).
 *         Reserves a contiguous block of sequence numbers in one CAS, amortising
 *         per-ID overhead for high-throughput bulk scenarios.  The count is no
 *         longer capped at MAX_SEQUENCE+1; batches larger than 4096 span multiple
 *         milliseconds automatically.
 *
 *  FIX-1  Sequence not reset after waitNextMillis in nextId().
 *         When the 12-bit sequence saturates (4095→4096), the original code left
 *         newSeq=4096 after advancing the clock.  Bit-12 of 4096 bleeds into
 *         MACHINE_LEFT, silently corrupting the machineId field for every even
 *         machineId (0, 2, 4 …) on each rollover event.  Now newSeq is reset to 0
 *         in that branch.
 *
 *  FIX-2  Same dangling baseSeq=4096 in nextIds() caused a wasted-millisecond
 *         cascade: available=0 → batch=0 → CAS writes stale state → loop
 *         immediately calls waitNextMillis a second time, skipping an entire ms.
 *         Fixed by resetting baseSeq=0 after waitNextMillis.
 */
public class SnowFlakeOptimized {

    // [OPT-1] Epoch: 2024-01-01T00:00:00Z — gives ~69 years headroom to ~2093
    private static final long START_STMP = 1704067200000L;

    private static final long SEQUENCE_BIT    = 12;
    private static final long MACHINE_BIT     = 5;
    private static final long DATACENTER_BIT  = 5;

    private static final long MAX_DATACENTER_NUM = ~(-1L << DATACENTER_BIT); // 31
    private static final long MAX_MACHINE_NUM    = ~(-1L << MACHINE_BIT);    // 31
    static final         long MAX_SEQUENCE       = ~(-1L << SEQUENCE_BIT);   // 4095

    private static final long MACHINE_LEFT    = SEQUENCE_BIT;
    private static final long DATACENTER_LEFT = SEQUENCE_BIT + MACHINE_BIT;
    static final         long TIMESTMP_LEFT   = DATACENTER_LEFT + DATACENTER_BIT; // 22

    /** [OPT-4] Maximum clock regression we will tolerate before throwing (ms). */
    private static final long MAX_BACKWARD_MS = 5L;

    private final long datacenterId;
    private final long machineId;

    // [OPT-2] Constant node contribution — pre-shifted at construction, reused every call
    private final long nodeId;

    // [OPT-3] Packed state: bits[63..12] = timestamp offset from epoch, bits[11..0] = sequence
    private final AtomicLong state;

    public SnowFlakeOptimized(long datacenterId, long machineId) {
        if (datacenterId > MAX_DATACENTER_NUM || datacenterId < 0)
            throw new IllegalArgumentException(
                "datacenterId out of range [0, " + MAX_DATACENTER_NUM + "]");
        if (machineId > MAX_MACHINE_NUM || machineId < 0)
            throw new IllegalArgumentException(
                "machineId out of range [0, " + MAX_MACHINE_NUM + "]");

        this.datacenterId = datacenterId;
        this.machineId    = machineId;

        // [OPT-2] Cache the fixed portion of every generated ID
        this.nodeId = (datacenterId << DATACENTER_LEFT) | (machineId << MACHINE_LEFT);

        // Initialise state with current timestamp offset, sequence = 0
        long nowOffset = System.currentTimeMillis() - START_STMP;
        this.state = new AtomicLong(nowOffset << SEQUENCE_BIT);
    }

    /**
     * Generate the next unique ID.
     *
     * Lock-free: uses a CAS loop rather than synchronized.
     * Under no contention this is a single volatile read + CAS write.
     * Under contention threads retry independently without blocking.
     */
    public long nextId() {
        while (true) {
            final long currentState = state.get();
            final long lastTs  = currentState >>> SEQUENCE_BIT;  // upper 52 bits
            final long nowTs   = System.currentTimeMillis() - START_STMP;

            final long newTs, newSeq;

            if (nowTs > lastTs) {
                // New millisecond — reset sequence
                newTs  = nowTs;
                newSeq = 0L;
            } else if (nowTs == lastTs) {
                // Same millisecond — advance sequence
                final long nextSeq = (currentState & MAX_SEQUENCE) + 1;
                if (nextSeq > MAX_SEQUENCE) {
                    // Sequence exhausted — spin until clock advances
                    // FIX-1: reset sequence to 0 for the new millisecond;
                    // leaving newSeq=4096 would corrupt bit-12 (MACHINE_LEFT)
                    // in the returned ID and advance lastTs by an extra ms.
                    newTs  = waitNextMillis(lastTs);
                    newSeq = 0L;
                } else {
                    newTs  = lastTs;
                    newSeq = nextSeq;
                }
            } else {
                // [OPT-4] Clock regression — tolerate small NTP drifts
                final long drift = lastTs - nowTs;
                if (drift <= MAX_BACKWARD_MS) {
                    Thread.onSpinWait(); // [OPT-5]
                    continue;
                }
                throw new RuntimeException(
                    "Clock moved backwards by " + drift + " ms "
                    + "(tolerance: " + MAX_BACKWARD_MS + " ms). Refusing to generate ID.");
            }

            final long newState = (newTs << SEQUENCE_BIT) | newSeq;
            if (state.compareAndSet(currentState, newState)) {
                // [OPT-2] nodeId already contains the shifted datacenter + machine bits
                return (newTs << TIMESTMP_LEFT) | nodeId | newSeq;
            }
            // CAS failed — another thread updated state concurrently; retry
            Thread.onSpinWait(); // [OPT-5]
        }
    }

    /**
     * [OPT-6] Batch generation — atomically reserve a contiguous range of
     * sequence numbers per millisecond, amortising the CAS cost over multiple IDs.
     *
     * Batches larger than MAX_SEQUENCE+1 (4096) automatically span multiple
     * milliseconds; the caller blocks until all IDs are reserved.
     *
     * @param count number of IDs to generate (must be ≥ 1)
     * @return array of {@code count} unique, strictly ordered IDs
     */
    public long[] nextIds(final int count) {
        if (count < 1)
            throw new IllegalArgumentException("count must be >= 1");

        final long[] ids = new long[count];
        int generated = 0;

        while (generated < count) {
            final long currentState = state.get();
            final long lastTs  = currentState >>> SEQUENCE_BIT;
            final long nowTs   = System.currentTimeMillis() - START_STMP;

            final long baseTs, baseSeq;
            if (nowTs > lastTs) {
                baseTs  = nowTs;
                baseSeq = 0L;
            } else if (nowTs == lastTs) {
                final long nextSeq = (currentState & MAX_SEQUENCE) + 1;
                if (nextSeq > MAX_SEQUENCE) {
                    // FIX-2: reset baseSeq=0 for the new millisecond.
                    // Without this, available=0, batch=0, and the CAS writes
                    // stale state, causing the next iteration to call
                    // waitNextMillis again — silently skipping an entire ms.
                    baseTs  = waitNextMillis(lastTs);
                    baseSeq = 0L;
                } else {
                    baseTs  = lastTs;
                    baseSeq = nextSeq;
                }
            } else {
                final long drift = lastTs - nowTs;
                if (drift <= MAX_BACKWARD_MS) {
                    Thread.onSpinWait();
                    continue;
                }
                throw new RuntimeException("Clock moved backwards by " + drift + " ms");
            }

            // How many IDs fit in this millisecond's remaining sequence space?
            final long remaining  = count - generated;
            final long available  = MAX_SEQUENCE - baseSeq + 1;
            final long batch      = Math.min(remaining, available);
            final long endSeq     = baseSeq + batch - 1;

            final long newState = (baseTs << SEQUENCE_BIT) | endSeq;
            if (state.compareAndSet(currentState, newState)) {
                for (long seq = baseSeq; seq <= endSeq; seq++) {
                    ids[generated++] = (baseTs << TIMESTMP_LEFT) | nodeId | seq;
                }
            } else {
                Thread.onSpinWait();
            }
        }
        return ids;
    }

    // [OPT-5] onSpinWait() inside the busy-wait loop
    private long waitNextMillis(final long lastTs) {
        long ts;
        do {
            Thread.onSpinWait();
            ts = System.currentTimeMillis() - START_STMP;
        } while (ts <= lastTs);
        return ts;
    }

    public static void main(String[] args) {
        SnowFlakeOptimized sf = new SnowFlakeOptimized(2, 3);

        System.out.println("=== Single ID generation ===");
        for (int i = 0; i < 10; i++) System.out.println(sf.nextId());

        System.out.println("\n=== Batch generation (20 IDs) ===");
        for (long id : sf.nextIds(20)) System.out.println(id);
    }
}
