/**
 * Twitter Snowflake distributed ID generation algorithm — Java implementation.
 * Original source: https://github.com/beyondfengyu/SnowFlake
 * (Comments translated from Chinese to English for clarity.)
 *
 * Generates unique 64-bit identifiers suitable for distributed systems.
 * Bit layout:  [ sign(1) | timestamp(41) | datacenterId(5) | machineId(5) | sequence(12) ]
 *
 * @author beyond
 * @date   2016/11/26
 */
public class SnowFlake {

    /** Starting timestamp (epoch offset) — November 26, 2016 */
    private final static long START_STMP = 1480166465631L;

    /** Bit-width of each field */
    private final static long SEQUENCE_BIT   = 12; // sequence number
    private final static long MACHINE_BIT    = 5;  // machine identifier
    private final static long DATACENTER_BIT = 5;  // data center identifier

    /** Maximum value of each field */
    private final static long MAX_DATACENTER_NUM = -1L ^ (-1L << DATACENTER_BIT); // 31
    private final static long MAX_MACHINE_NUM    = -1L ^ (-1L << MACHINE_BIT);    // 31
    private final static long MAX_SEQUENCE       = -1L ^ (-1L << SEQUENCE_BIT);   // 4095

    /** Left-shift offsets for composing the final ID */
    private final static long MACHINE_LEFT    = SEQUENCE_BIT;
    private final static long DATACENTER_LEFT = SEQUENCE_BIT + MACHINE_BIT;
    private final static long TIMESTMP_LEFT   = DATACENTER_LEFT + DATACENTER_BIT;

    private long datacenterId;          // data center
    private long machineId;             // machine identifier
    private long sequence   = 0L;       // sequence counter
    private long lastStmp   = -1L;      // last-used timestamp

    public SnowFlake(long datacenterId, long machineId) {
        if (datacenterId > MAX_DATACENTER_NUM || datacenterId < 0) {
            throw new IllegalArgumentException(
                "datacenterId can't be greater than MAX_DATACENTER_NUM or less than 0");
        }
        if (machineId > MAX_MACHINE_NUM || machineId < 0) {
            throw new IllegalArgumentException(
                "machineId can't be greater than MAX_MACHINE_NUM or less than 0");
        }
        this.datacenterId = datacenterId;
        this.machineId    = machineId;
    }

    /**
     * Generate the next unique ID.
     * Method is synchronized — only one thread may execute at a time.
     */
    public synchronized long nextId() {
        long currStmp = getNewstmp();
        if (currStmp < lastStmp) {
            throw new RuntimeException("Clock moved backwards. Refusing to generate id");
        }

        if (currStmp == lastStmp) {
            // Same millisecond: increment sequence
            sequence = (sequence + 1) & MAX_SEQUENCE;
            // Sequence saturated within this millisecond — wait for next ms
            if (sequence == 0L) {
                currStmp = getNextMill();
            }
        } else {
            // New millisecond: reset sequence
            sequence = 0L;
        }

        lastStmp = currStmp;

        return (currStmp - START_STMP) << TIMESTMP_LEFT  // timestamp portion
                | datacenterId << DATACENTER_LEFT          // data-center portion
                | machineId    << MACHINE_LEFT             // machine portion
                | sequence;                                // sequence portion
    }

    private long getNextMill() {
        long mill = getNewstmp();
        while (mill <= lastStmp) {
            mill = getNewstmp();
        }
        return mill;
    }

    private long getNewstmp() {
        return System.currentTimeMillis();
    }

    public static void main(String[] args) {
        SnowFlake snowFlake = new SnowFlake(2, 3);
        for (int i = 0; i < (1 << 12); i++) {
            System.out.println(snowFlake.nextId());
        }
    }
}
