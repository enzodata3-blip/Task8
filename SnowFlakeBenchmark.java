import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;

/**
 * JMH-style benchmark comparing SnowFlake (original) vs SnowFlakeOptimized.
 *
 * Measures:
 *   1. Single-threaded throughput (IDs/sec)
 *   2. Multi-threaded throughput (2, 4, 8, 16 threads)
 *   3. Latency percentiles — p50, p95, p99, p99.9 (single thread)
 *   4. Uniqueness verification
 *   5. Batch throughput (nextIds)
 *
 * Usage:
 *   javac SnowFlake.java SnowFlakeOptimized.java SnowFlakeBenchmark.java
 *   java SnowFlakeBenchmark
 */
public class SnowFlakeBenchmark {

    private static final int WARMUP_ROUNDS      = 3;
    private static final int MEASURE_ROUNDS     = 5;
    private static final int SINGLE_ITERATIONS  = 500_000;
    private static final int MULTI_ITER_THREAD  = 200_000; // per thread
    private static final int LATENCY_SAMPLES    = 100_000;

    // -----------------------------------------------------------------------
    // 1. Single-threaded throughput
    // -----------------------------------------------------------------------
    private static long benchSingle(Object sf, int n) {
        long t0 = System.nanoTime();
        if (sf instanceof SnowFlake) {
            SnowFlake s = (SnowFlake) sf;
            for (int i = 0; i < n; i++) s.nextId();
        } else {
            SnowFlakeOptimized s = (SnowFlakeOptimized) sf;
            for (int i = 0; i < n; i++) s.nextId();
        }
        return System.nanoTime() - t0;
    }

    // -----------------------------------------------------------------------
    // 2. Multi-threaded throughput
    // -----------------------------------------------------------------------
    private static long benchMulti(Object sf, int threads, int perThread) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier start  = new CyclicBarrier(threads + 1);

        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                try {
                    start.await();
                    if (sf instanceof SnowFlake) {
                        SnowFlake s = (SnowFlake) sf;
                        for (int i = 0; i < perThread; i++) s.nextId();
                    } else {
                        SnowFlakeOptimized s = (SnowFlakeOptimized) sf;
                        for (int i = 0; i < perThread; i++) s.nextId();
                    }
                } catch (Exception e) { Thread.currentThread().interrupt(); }
            });
        }

        start.await(); // release all threads simultaneously
        long t0 = System.nanoTime();
        pool.shutdown();
        pool.awaitTermination(60, TimeUnit.SECONDS);
        return System.nanoTime() - t0;
    }

    // -----------------------------------------------------------------------
    // 3. Latency percentiles
    // -----------------------------------------------------------------------
    private static long[] benchLatency(Object sf, int n) {
        long[] lat = new long[n];
        if (sf instanceof SnowFlake) {
            SnowFlake s = (SnowFlake) sf;
            for (int i = 0; i < n; i++) {
                long t = System.nanoTime(); s.nextId(); lat[i] = System.nanoTime() - t;
            }
        } else {
            SnowFlakeOptimized s = (SnowFlakeOptimized) sf;
            for (int i = 0; i < n; i++) {
                long t = System.nanoTime(); s.nextId(); lat[i] = System.nanoTime() - t;
            }
        }
        Arrays.sort(lat);
        return new long[]{
            lat[n / 2],
            lat[(int)(n * 0.95)],
            lat[(int)(n * 0.99)],
            lat[(int)(n * 0.999)]
        };
    }

    // -----------------------------------------------------------------------
    // 4. Uniqueness check
    // -----------------------------------------------------------------------
    private static boolean checkUnique(Object sf, int n) {
        Set<Long> seen = new HashSet<>(n * 2);
        if (sf instanceof SnowFlake) {
            SnowFlake s = (SnowFlake) sf;
            for (int i = 0; i < n; i++) if (!seen.add(s.nextId())) return false;
        } else {
            SnowFlakeOptimized s = (SnowFlakeOptimized) sf;
            for (int i = 0; i < n; i++) if (!seen.add(s.nextId())) return false;
        }
        return true;
    }

    // -----------------------------------------------------------------------
    // 5. Batch throughput (optimized only)
    // -----------------------------------------------------------------------
    private static double benchBatch(SnowFlakeOptimized sf, int batchSize, int rounds) {
        long total = 0;
        for (int r = 0; r < rounds; r++) {
            long t0 = System.nanoTime();
            sf.nextIds(batchSize);
            total += System.nanoTime() - t0;
        }
        double avgMs = total / 1e6 / rounds;
        return batchSize / (avgMs / 1000.0);
    }

    // -----------------------------------------------------------------------
    // Main
    // -----------------------------------------------------------------------
    public static void main(String[] args) throws Exception {
        System.out.println("╔══════════════════════════════════════════════════════════════╗");
        System.out.println("║    SnowFlake Original vs Optimized  —  Benchmark Report      ║");
        System.out.println("╚══════════════════════════════════════════════════════════════╝");

        SnowFlake          orig = new SnowFlake(2, 3);
        SnowFlakeOptimized opt  = new SnowFlakeOptimized(2, 3);

        // Warmup
        System.out.print("\nWarming up JIT");
        for (int i = 0; i < WARMUP_ROUNDS; i++) {
            benchSingle(orig, SINGLE_ITERATIONS);
            benchSingle(opt,  SINGLE_ITERATIONS);
            System.out.print(".");
        }
        System.out.println(" done.\n");

        // ── 1. Single-thread throughput ──────────────────────────────────────
        System.out.println("─── 1. Single-threaded Throughput (" + SINGLE_ITERATIONS + " IDs × " + MEASURE_ROUNDS + " rounds) ───");
        long origNs = 0, optNs = 0;
        for (int r = 0; r < MEASURE_ROUNDS; r++) {
            origNs += benchSingle(orig, SINGLE_ITERATIONS);
            optNs  += benchSingle(opt,  SINGLE_ITERATIONS);
        }
        double origAvg = origNs / 1e6 / MEASURE_ROUNDS;
        double optAvg  = optNs  / 1e6 / MEASURE_ROUNDS;
        double origTps = SINGLE_ITERATIONS / (origAvg / 1000.0);
        double optTps  = SINGLE_ITERATIONS / (optAvg  / 1000.0);
        System.out.printf("  Original  : %,.0f IDs/sec  (%.2f ms avg)%n", origTps, origAvg);
        System.out.printf("  Optimized : %,.0f IDs/sec  (%.2f ms avg)%n", optTps,  optAvg);
        System.out.printf("  Speedup   : %.2fx%n%n", optTps / origTps);

        // ── 2. Multi-thread throughput ───────────────────────────────────────
        int[] threadCounts = {2, 4, 8, 16};
        System.out.println("─── 2. Multi-threaded Throughput (" + MULTI_ITER_THREAD + " IDs/thread) ───────────────");
        System.out.printf("  %-8s  %-22s  %-22s  %-8s%n",
            "Threads", "Original (IDs/sec)", "Optimized (IDs/sec)", "Speedup");
        System.out.println("  " + "─".repeat(68));
        for (int tc : threadCounts) {
            long ot = benchMulti(orig, tc, MULTI_ITER_THREAD);
            long nt = benchMulti(opt,  tc, MULTI_ITER_THREAD);
            long total = (long) tc * MULTI_ITER_THREAD;
            double oTps = total / (ot / 1e9);
            double nTps = total / (nt / 1e9);
            System.out.printf("  %-8d  %-22,.0f  %-22,.0f  %.2fx%n",
                tc, oTps, nTps, nTps / oTps);
        }
        System.out.println();

        // ── 3. Latency percentiles ───────────────────────────────────────────
        System.out.println("─── 3. Latency Percentiles — Single Thread (" + LATENCY_SAMPLES + " samples) ──────────");
        long[] oLat = benchLatency(orig, LATENCY_SAMPLES);
        long[] nLat = benchLatency(opt,  LATENCY_SAMPLES);
        String[] pctls = {"p50", "p95", "p99", "p99.9"};
        System.out.printf("  %-8s  %-20s  %-20s  %-12s%n",
            "Pctile", "Original (ns)", "Optimized (ns)", "Improvement");
        System.out.println("  " + "─".repeat(64));
        for (int i = 0; i < pctls.length; i++) {
            double improv = 100.0 * (oLat[i] - nLat[i]) / oLat[i];
            System.out.printf("  %-8s  %-20d  %-20d  -%.1f%%%n",
                pctls[i], oLat[i], nLat[i], improv);
        }
        System.out.println();

        // ── 4. Uniqueness ────────────────────────────────────────────────────
        System.out.println("─── 4. Uniqueness Verification (100k IDs) ──────────────────────");
        System.out.println("  Original  : " + (checkUnique(orig, 100_000) ? "PASS" : "FAIL — duplicates!"));
        System.out.println("  Optimized : " + (checkUnique(opt,  100_000) ? "PASS" : "FAIL — duplicates!"));
        System.out.println();

        // ── 5. Batch throughput ──────────────────────────────────────────────
        System.out.println("─── 5. Batch Throughput — nextIds() (optimized only) ───────────");
        // Sizes > 4096 span multiple milliseconds (cross-ms batching, FIX-2 enables this)
        int[] batchSizes = {16, 64, 256, 1024, 4096, 16384, 65536};
        System.out.printf("  %-10s  %-22s  %-10s%n", "Batch Size", "Throughput (IDs/sec)", "Spans ms?");
        System.out.println("  " + "─".repeat(48));
        for (int bs : batchSizes) {
            double tps = benchBatch(opt, bs, bs <= 4096 ? 1000 : 100);
            System.out.printf("  %-10d  %-22,.0f  %-10s%n", bs, tps, bs > 4096 ? "yes" : "no");
        }

        System.out.println("\n══ Benchmark complete ══");
    }
}
