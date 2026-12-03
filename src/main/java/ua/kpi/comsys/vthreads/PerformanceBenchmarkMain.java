package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Load test of the three implementations.
 * <p>
 * For every approach: a warm-up phase (1 000 requests) for the JIT, then an execution phase
 * (10 000 concurrent requests). The requests are fired by 10 000 virtual "client" threads,
 * so the load generator itself does not consume OS threads and is the same for all approaches.
 * <p>
 * Optional arguments: {@code --requests=10000 --warmup=1000 --pool=200}.
 */
public final class PerformanceBenchmarkMain {

    private static final long MB = 1024 * 1024;

    private record Approach(String name, Supplier<ClosableScoringEngine> factory) {}

    private record BenchmarkResult(
            String approach,
            int requests,
            long totalTimeMs,
            double throughput,
            double p50Ms,
            double p95Ms,
            double p99Ms,
            int peakPlatformThreads,
            long heapUsedMb,
            long peakHeapUsedMb,
            int approved,
            int declined,
            int errors
    ) {}

    private record LoadResult(long wallNanos, long[] latenciesNanos, int approved, int declined, int errors) {}

    private PerformanceBenchmarkMain() {
    }

    public static void main(String[] args) {
        int requests = intArg(args, "requests", 10_000);
        int warmup = intArg(args, "warmup", 1_000);
        int poolSize = intArg(args, "pool", 200);

        List<ScoringAgency> agencies = SimulatedScoringAgency.defaultAgencies();
        List<Approach> approaches = List.of(
                new Approach("ThreadPoolExecutor (" + poolSize + " threads)",
                        () -> new ThreadPoolScoringEngine(agencies, poolSize)),
                new Approach("CompletableFuture (" + poolSize + " threads)",
                        () -> new CompletableFutureScoringEngine(agencies, poolSize)),
                new Approach("Virtual Threads",
                        () -> new VirtualThreadScoringEngine(agencies))
        );

        System.out.printf(Locale.US, "Java %s, %d CPU cores, max heap %d MB%n",
                Runtime.version(), Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() / MB);
        System.out.printf(Locale.US, "Warm-up: %d requests, execution: %d requests, platform pool size: %d%n%n",
                warmup, requests, poolSize);

        List<BenchmarkResult> results = new ArrayList<>();
        for (Approach approach : approaches) {
            BenchmarkResult result = runApproach(approach, warmup, requests);
            printResult(result);
            results.add(result);
        }
        printSummary(results);
    }

    private static BenchmarkResult runApproach(Approach approach, int warmup, int requests) {
        System.out.println("=== " + approach.name() + " ===");
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();

        try (ClosableScoringEngine engine = approach.factory().get()) {
            // 1. Warm-up phase
            System.out.printf("Warm-up (%d requests)...%n", warmup);
            runLoad(engine, generateRequests(warmup), null);

            // 2. Execution phase
            System.gc();
            threads.resetPeakThreadCount();
            AtomicLong peakHeap = new AtomicLong(usedHeapMb());
            System.out.printf("Execution (%d requests)...%n", requests);
            LoadResult load = runLoad(engine, generateRequests(requests), peakHeap);

            // 3. Metrics
            long heapUsed = usedHeapMb();
            int peakThreads = threads.getPeakThreadCount();
            long[] sorted = load.latenciesNanos().clone();
            Arrays.sort(sorted);
            long totalMs = load.wallNanos() / 1_000_000;
            double throughput = requests / (load.wallNanos() / 1e9);

            return new BenchmarkResult(approach.name(), requests, totalMs, throughput,
                    percentileMs(sorted, 50), percentileMs(sorted, 95), percentileMs(sorted, 99),
                    peakThreads, heapUsed, Math.max(peakHeap.get(), heapUsed),
                    load.approved(), load.declined(), load.errors());
        }
    }

    /**
     * Fires all requests at once, one virtual client thread per request, and waits for all of them.
     */
    private static LoadResult runLoad(FinancialScoringEngine engine, List<CreditRequest> requests, AtomicLong peakHeap) {
        long[] latencies = new long[requests.size()];
        AtomicInteger approved = new AtomicInteger();
        AtomicInteger declined = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();

        Thread heapSampler = peakHeap == null ? null : Thread.ofVirtual().start(() -> sampleHeap(peakHeap));

        long start = System.nanoTime();
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < requests.size(); i++) {
                int index = i;
                CreditRequest request = requests.get(i);
                clients.submit(() -> {
                    long t0 = System.nanoTime();
                    try {
                        ScoringVerdict verdict = engine.evaluateRequest(request);
                        (verdict.approved() ? approved : declined).incrementAndGet();
                    } catch (RuntimeException e) {
                        errors.incrementAndGet();
                    } finally {
                        latencies[index] = System.nanoTime() - t0;
                    }
                });
            }
        } // close() waits until every client has finished
        long wallNanos = System.nanoTime() - start;

        if (heapSampler != null) {
            heapSampler.interrupt();
        }
        return new LoadResult(wallNanos, latencies, approved.get(), declined.get(), errors.get());
    }

    private static void sampleHeap(AtomicLong peakHeap) {
        while (!Thread.currentThread().isInterrupted()) {
            peakHeap.accumulateAndGet(usedHeapMb(), Math::max);
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static List<CreditRequest> generateRequests(int count) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<CreditRequest> requests = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String taxId = String.format("%010d", random.nextLong(10_000_000_000L));
            BigDecimal amount = BigDecimal.valueOf(random.nextDouble(1_000, 1_000_000))
                    .setScale(2, RoundingMode.HALF_UP);
            int term = random.nextInt(1, 121);
            requests.add(new CreditRequest(taxId, amount, term));
        }
        return requests;
    }

    static long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / MB;
    }

    /**
     * Nearest-rank percentile of an already sorted array, in milliseconds.
     */
    static double percentileMs(long[] sortedNanos, double percentile) {
        if (sortedNanos.length == 0) {
            return 0;
        }
        int rank = (int) Math.ceil(percentile / 100.0 * sortedNanos.length);
        int index = Math.clamp(rank - 1, 0, sortedNanos.length - 1);
        return sortedNanos[index] / 1_000_000.0;
    }

    private static void printResult(BenchmarkResult r) {
        System.out.printf(Locale.US, "Total time:          %,d ms%n", r.totalTimeMs());
        System.out.printf(Locale.US, "Throughput:          %,.1f ops/sec%n", r.throughput());
        System.out.printf(Locale.US, "Latency p50/p95/p99: %,.1f / %,.1f / %,.1f ms%n", r.p50Ms(), r.p95Ms(), r.p99Ms());
        System.out.printf(Locale.US, "Peak OS threads:     %d%n", r.peakPlatformThreads());
        System.out.printf(Locale.US, "Heap used:           %d MB (peak during run: %d MB)%n", r.heapUsedMb(), r.peakHeapUsedMb());
        System.out.printf(Locale.US, "Verdicts:            %d approved, %d declined, %d errors%n%n",
                r.approved(), r.declined(), r.errors());
    }

    private static void printSummary(List<BenchmarkResult> results) {
        String format = "%-34s | %10s | %12s | %9s | %9s | %9s | %11s | %9s%n";
        System.out.println("=== Summary ===");
        System.out.printf(Locale.US, format, "Approach", "Total, ms", "ops/sec", "p50, ms", "p95, ms", "p99, ms",
                "OS threads", "Heap, MB");
        System.out.println("-".repeat(125));
        for (BenchmarkResult r : results) {
            System.out.printf(Locale.US, format, r.approach(),
                    String.format(Locale.US, "%,d", r.totalTimeMs()),
                    String.format(Locale.US, "%,.1f", r.throughput()),
                    String.format(Locale.US, "%,.0f", r.p50Ms()),
                    String.format(Locale.US, "%,.0f", r.p95Ms()),
                    String.format(Locale.US, "%,.0f", r.p99Ms()),
                    r.peakPlatformThreads(),
                    r.peakHeapUsedMb());
        }
    }

    private static int intArg(String[] args, String name, int defaultValue) {
        String prefix = "--" + name + "=";
        for (String arg : args) {
            if (arg.startsWith(prefix)) {
                int value = Integer.parseInt(arg.substring(prefix.length()));
                if (value < 1) {
                    throw new IllegalArgumentException(name + " must be positive");
                }
                return value;
            }
        }
        return defaultValue;
    }
}
