import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Performance comparison between original and optimized SnowFlake implementations
 */
public class PerformanceComparison {

    private static final int WARMUP_ITERATIONS = 10000;
    private static final int TEST_ITERATIONS = 1000000;
    private static final int THREAD_COUNT = 10;

    public static void main(String[] args) throws Exception {
        System.out.println("=".repeat(80));
        System.out.println("SNOWFLAKE ALGORITHM - PERFORMANCE COMPARISON");
        System.out.println("=".repeat(80));
        System.out.println();

        // Test 1: Single-threaded throughput
        System.out.println("TEST 1: Single-Threaded Throughput");
        System.out.println("-".repeat(80));
        testSingleThreaded();
        System.out.println();

        // Test 2: Multi-threaded throughput
        System.out.println("TEST 2: Multi-Threaded Throughput (" + THREAD_COUNT + " threads)");
        System.out.println("-".repeat(80));
        testMultiThreaded();
        System.out.println();

        // Test 3: ID Uniqueness validation
        System.out.println("TEST 3: ID Uniqueness Validation");
        System.out.println("-".repeat(80));
        testUniqueness();
        System.out.println();

        // Test 4: ID Ordering validation
        System.out.println("TEST 4: ID Ordering Validation");
        System.out.println("-".repeat(80));
        testOrdering();
        System.out.println();

        // Test 5: Sequence overflow handling
        System.out.println("TEST 5: Sequence Overflow Handling");
        System.out.println("-".repeat(80));
        testSequenceOverflow();
        System.out.println();

        System.out.println("=".repeat(80));
        System.out.println("TESTS COMPLETED");
        System.out.println("=".repeat(80));
    }

    private static void testSingleThreaded() {
        SnowFlake original = new SnowFlake(1, 1);
        SnowFlakeOptimized optimized = new SnowFlakeOptimized(1, 1);

        // Warmup
        System.out.println("Warming up...");
        for (int i = 0; i < WARMUP_ITERATIONS; i++) {
            original.nextId();
            optimized.nextId();
        }

        // Test original
        System.out.println("Testing original implementation...");
        long startOriginal = System.nanoTime();
        for (int i = 0; i < TEST_ITERATIONS; i++) {
            original.nextId();
        }
        long endOriginal = System.nanoTime();
        double durationOriginalMs = (endOriginal - startOriginal) / 1_000_000.0;

        // Test optimized
        System.out.println("Testing optimized implementation...");
        long startOptimized = System.nanoTime();
        for (int i = 0; i < TEST_ITERATIONS; i++) {
            optimized.nextId();
        }
        long endOptimized = System.nanoTime();
        double durationOptimizedMs = (endOptimized - startOptimized) / 1_000_000.0;

        // Results
        double throughputOriginal = TEST_ITERATIONS / (durationOriginalMs / 1000.0);
        double throughputOptimized = TEST_ITERATIONS / (durationOptimizedMs / 1000.0);
        double improvement = ((throughputOptimized - throughputOriginal) / throughputOriginal) * 100;

        System.out.println("\nResults:");
        System.out.printf("  Original:  %,d IDs in %.2f ms (%.0f IDs/sec)%n",
            TEST_ITERATIONS, durationOriginalMs, throughputOriginal);
        System.out.printf("  Optimized: %,d IDs in %.2f ms (%.0f IDs/sec)%n",
            TEST_ITERATIONS, durationOptimizedMs, throughputOptimized);
        System.out.printf("  Improvement: %.1f%%%n", improvement);
        System.out.println("  " + optimized.getStats());
    }

    private static void testMultiThreaded() throws Exception {
        final int IDS_PER_THREAD = TEST_ITERATIONS / THREAD_COUNT;

        // Test original
        System.out.println("Testing original implementation...");
        SnowFlake original = new SnowFlake(1, 1);
        long durationOriginal = runMultiThreadedTest(
            () -> original.nextId(),
            THREAD_COUNT,
            IDS_PER_THREAD
        );

        // Test optimized
        System.out.println("Testing optimized implementation...");
        SnowFlakeOptimized optimized = new SnowFlakeOptimized(1, 1);
        long durationOptimized = runMultiThreadedTest(
            () -> optimized.nextId(),
            THREAD_COUNT,
            IDS_PER_THREAD
        );

        // Results
        double throughputOriginal = (THREAD_COUNT * IDS_PER_THREAD) / (durationOriginal / 1000.0);
        double throughputOptimized = (THREAD_COUNT * IDS_PER_THREAD) / (durationOptimized / 1000.0);
        double improvement = ((throughputOptimized - throughputOriginal) / throughputOriginal) * 100;

        System.out.println("\nResults:");
        System.out.printf("  Original:  %,d IDs in %,d ms (%.0f IDs/sec)%n",
            THREAD_COUNT * IDS_PER_THREAD, durationOriginal, throughputOriginal);
        System.out.printf("  Optimized: %,d IDs in %,d ms (%.0f IDs/sec)%n",
            THREAD_COUNT * IDS_PER_THREAD, durationOptimized, throughputOptimized);
        System.out.printf("  Improvement: %.1f%%%n", improvement);
        System.out.println("  " + optimized.getStats());
    }

    private static long runMultiThreadedTest(IdGenerator generator, int threadCount, int idsPerThread)
            throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        AtomicLong counter = new AtomicLong(0);

        long start = System.currentTimeMillis();

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                for (int j = 0; j < idsPerThread; j++) {
                    generator.generate();
                    counter.incrementAndGet();
                }
            });
        }

        executor.shutdown();
        executor.awaitTermination(60, TimeUnit.SECONDS);

        long end = System.currentTimeMillis();
        long duration = end - start;

        System.out.printf("  Generated %,d IDs with %d threads%n", counter.get(), threadCount);

        return duration;
    }

    private static void testUniqueness() {
        SnowFlakeOptimized snowFlake = new SnowFlakeOptimized(2, 3);
        Set<Long> ids = new HashSet<>();

        int testSize = 100000;
        System.out.printf("Generating %,d IDs and checking uniqueness...%n", testSize);

        for (int i = 0; i < testSize; i++) {
            long id = snowFlake.nextId();
            if (!ids.add(id)) {
                System.out.println("  ❌ FAILED: Duplicate ID found: " + id);
                return;
            }
        }

        System.out.printf("  ✅ PASSED: All %,d IDs are unique%n", testSize);
    }

    private static void testOrdering() {
        SnowFlakeOptimized snowFlake = new SnowFlakeOptimized(2, 3);

        int testSize = 10000;
        System.out.printf("Generating %,d IDs and checking ordering...%n", testSize);

        long previousId = snowFlake.nextId();
        for (int i = 1; i < testSize; i++) {
            long currentId = snowFlake.nextId();
            if (currentId <= previousId) {
                System.out.printf("  ❌ FAILED: IDs not ordered (prev: %d, current: %d)%n",
                    previousId, currentId);
                return;
            }
            previousId = currentId;
        }

        System.out.printf("  ✅ PASSED: All %,d IDs are properly ordered%n", testSize);
    }

    private static void testSequenceOverflow() {
        SnowFlakeOptimized snowFlake = new SnowFlakeOptimized(1, 1);

        System.out.println("Generating 5000 IDs rapidly to trigger sequence overflow...");

        long start = System.nanoTime();
        Set<Long> ids = new HashSet<>();

        for (int i = 0; i < 5000; i++) {
            long id = snowFlake.nextId();
            ids.add(id);
        }

        long end = System.nanoTime();
        double durationMs = (end - start) / 1_000_000.0;

        System.out.printf("  Generated %,d unique IDs in %.2f ms%n", ids.size(), durationMs);
        System.out.println("  " + snowFlake.getStats());

        if (ids.size() == 5000) {
            System.out.println("  ✅ PASSED: All IDs unique, overflow handled correctly");
        } else {
            System.out.println("  ❌ FAILED: Duplicate IDs detected");
        }
    }

    @FunctionalInterface
    private interface IdGenerator {
        long generate();
    }
}
