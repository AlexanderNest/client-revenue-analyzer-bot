package ru.nesterov.bot;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/**
 * Последовательная (FIFO) обработка updates внутри одного chatId с параллелизмом между разными чатами.
 * Блокировка используется только на короткие операции с внутренними очередями, никогда — на выполнение задач.
 */
@Component
@Slf4j
public class ChatSerialExecutor {
    private final ExecutorService executorService;
    private final Map<Long, QueueState> queues = new HashMap<>();

    public ChatSerialExecutor(ExecutorService executorService) {
        this.executorService = executorService;
    }

    public void execute(long chatId, Runnable task) {
        QueueState queue;
        boolean startDraining = false;
        synchronized (queues) {
            queue = queues.computeIfAbsent(chatId, id -> new QueueState());
            queue.tasks.offer(task);
            if (!queue.running) {
                queue.running = true;
                startDraining = true;
            }
        }
        if (startDraining) {
            executorService.execute(() -> drain(chatId, queue));
        }
    }

    private void drain(long chatId, QueueState queue) {
        while (true) {
            Runnable next;
            synchronized (queues) {
                next = queue.tasks.poll();
                if (next == null) {
                    // Пустая очередь удаляется. Новые задачи создадут новую очередь,
                    // при этом текущий drainer уже не будет выполнять задачи, поэтому FIFO не нарушится.
                    queues.remove(chatId, queue);
                    return;
                }
            }
            try {
                next.run();
            } catch (Exception e) {
                log.error("Ошибка при обработке update для чата {}", chatId, e);
            }
        }
    }

    public int activeQueuesCount() {
        synchronized (queues) {
            return queues.size();
        }
    }

    private static class QueueState {
        final Deque<Runnable> tasks = new ArrayDeque<>();
        boolean running;
    }
}
