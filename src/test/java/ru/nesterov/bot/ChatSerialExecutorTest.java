package ru.nesterov.bot;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatSerialExecutorTest {
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private final ChatSerialExecutor executor = new ChatSerialExecutor(pool);

    @AfterEach
    void shutdown() throws InterruptedException {
        pool.shutdown();
        pool.awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void sameChatTasksNeverRunConcurrentlyAndPreserveFifoOrder() throws InterruptedException {
        int count = 50;
        List<Integer> order = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maxActive = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(count);

        for (int i = 0; i < count; i++) {
            final int index = i;
            executor.execute(777L, () -> {
                int current = active.incrementAndGet();
                maxActive.accumulateAndGet(current, Math::max);
                try {
                    Thread.sleep(2);
                    order.add(index);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    active.decrementAndGet();
                    done.countDown();
                }
            });
        }

        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(1, maxActive.get(), "Задачи одного чата не должны выполняться одновременно");
        assertEquals(count, order.size());
        for (int i = 0; i < count; i++) {
            assertEquals(i, order.get(i), "Нарушен порядок FIFO на позиции " + i);
        }
    }

    @Test
    void differentChatsCanRunInParallel() throws InterruptedException {
        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);

        for (long chat : new long[]{1L, 2L}) {
            executor.execute(chat, () -> {
                bothStarted.countDown();
                try {
                    release.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }

        assertTrue(bothStarted.await(2, TimeUnit.SECONDS), "Разные чаты должны выполняться параллельно");
        release.countDown();
        assertTrue(done.await(2, TimeUnit.SECONDS));
    }

    @Test
    void exceptionInOneTaskDoesNotStopQueueAndEmptyQueuesAreRemoved() throws Exception {
        List<String> executed = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch firstDone = new CountDownLatch(1);

        // Проверяем также гонку «пустая очередь удалена» -> «сразу новая задача в тот же чат»
        for (int round = 0; round < 30; round++) {
            CountDownLatch roundDone = new CountDownLatch(2);
            executor.execute(42L, () -> {
                roundDone.countDown();
                throw new RuntimeException("Ошибка одной задачи");
            });
            executor.execute(42L, roundDone::countDown);
            assertTrue(roundDone.await(5, TimeUnit.SECONDS));
            firstDone.countDown();

            // Сразу после завершения отправляем следующую пару задач, пока очередь могла очищаться
            CountDownLatch afterEmptyCheck = new CountDownLatch(1);
            executor.execute(42L, afterEmptyCheck::countDown);
            assertTrue(afterEmptyCheck.await(5, TimeUnit.SECONDS));
        }

        long deadline = System.currentTimeMillis() + 2000;
        while (executor.activeQueuesCount() != 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(0, executor.activeQueuesCount(), "Пустые очереди должны удаляться");
    }
}
