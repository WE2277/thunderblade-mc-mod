package com.antigravity.thunderblade;

import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class ThunderScheduler {
    private static final List<ScheduledTask> TASKS = new ArrayList<>();

    public static void schedule(int delayTicks, Runnable action) {
        synchronized (TASKS) {
            TASKS.add(new ScheduledTask(delayTicks, action));
        }
    }

    public static void tick(MinecraftServer server) {
        List<Runnable> ready = new ArrayList<>();
        synchronized (TASKS) {
            Iterator<ScheduledTask> it = TASKS.iterator();
            while (it.hasNext()) {
                ScheduledTask task = it.next();
                task.ticksRemaining--;
                if (task.ticksRemaining <= 0) {
                    ready.add(task.action);
                    it.remove();
                }
            }
        }
        for (Runnable action : ready) {
            try {
                action.run();
            } catch (Exception e) {
                ThunderbladeMod.LOGGER.error("Error running scheduled thunder effect", e);
            }
        }
    }

    private static class ScheduledTask {
        int ticksRemaining;
        final Runnable action;

        ScheduledTask(int delayTicks, Runnable action) {
            this.ticksRemaining = Math.max(1, delayTicks);
            this.action = action;
        }
    }
}
