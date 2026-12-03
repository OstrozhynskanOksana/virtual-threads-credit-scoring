package ua.kpi.comsys.vthreads;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates daemon platform threads with readable names, e.g. {@code platform-pool-7}.
 */
final class NamedThreadFactory implements ThreadFactory {

    private final String prefix;
    private final AtomicInteger counter = new AtomicInteger();

    NamedThreadFactory(String prefix) {
        this.prefix = prefix;
    }

    @Override
    public Thread newThread(Runnable task) {
        return Thread.ofPlatform()
                .name(prefix + "-" + counter.incrementAndGet())
                .daemon(true)
                .unstarted(task);
    }
}
