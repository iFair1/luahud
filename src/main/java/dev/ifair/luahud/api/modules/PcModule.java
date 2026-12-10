package dev.ifair.luahud.api.modules;

//? if <1.21.5 {
import com.mojang.blaze3d.platform.GlDebugInfo;
import org.lwjgl.glfw.GLFW;
//?} else {
/*import com.mojang.blaze3d.systems.RenderSystem;
*///?}
import com.sun.management.OperatingSystemMXBean;
import dev.ifair.luahud.api.LuaApiRegistrar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GlTimer;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.GraphicsCard;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class PcModule {
    private static final long MIB = 1024 * 1024;
    private static final long CPU_SAMPLE_INTERVAL = TimeUnit.SECONDS.toNanos(1);
    private static long lastCpuSample = System.nanoTime() - CPU_SAMPLE_INTERVAL;
    private static int systemCpuUsage;

    private PcModule() {}

    private static final class Hardware {
        private static final SystemInfo INFO = new SystemInfo();
        private static final CentralProcessor PROCESSOR = INFO.getHardware().getProcessor();
        private static final List<GraphicsCard> CARDS = INFO.getHardware().getGraphicsCards();
        private static final GlobalMemory MEMORY = INFO.getHardware().getMemory();
    }

    public static void register(LuaApiRegistrar api, MinecraftClient client) {
        Runtime runtime = Runtime.getRuntime();

        api.root().namespace("pc", pc -> {
            pc.namespace("cpu", cpu -> cpu
                    .string("name", "Processor name", () -> Hardware.PROCESSOR.getProcessorIdentifier().getName())
                    .integer("cores", "Physical core count", Hardware.PROCESSOR::getPhysicalProcessorCount)
                    .integer("threads", "Logical processor count", Hardware.PROCESSOR::getLogicalProcessorCount)
                    .integer("usage", "Minecraft process CPU usage percent", PcModule::getCpuUsage)
                    .integer("systemUsage", "System CPU usage percent, sampled at most once per second; -1 when unavailable",
                            PcModule::getSystemCpuUsage));
            pc.namespace("gpu", gpu -> gpu
                    .string("name", "Primary graphics card name", () -> Hardware.CARDS.isEmpty() ? "Unknown GPU" : Hardware.CARDS.getFirst().getName())
                    .string("renderer", "Graphics renderer used by Minecraft, or Unknown GPU when unavailable", PcModule::getGpuRenderer)
                    .integer("usage", "Minecraft GPU usage percent, or -1 when unavailable", () -> getGpuUsage(client)));
            pc.namespace("ram", ram -> ram
                    .integer("total", "Total system RAM in MiB", () -> (int) (Hardware.MEMORY.getTotal() / MIB))
                    .integer("available", "Available system RAM in MiB", () -> (int) (Hardware.MEMORY.getAvailable() / MIB)));
            pc.namespace("memory", memory -> memory
                    .integer("used", "Memory used in MiB", () -> (int) ((runtime.totalMemory() - runtime.freeMemory()) / MIB))
                    .integer("allocated", "Memory allocated in MiB", () -> (int) (runtime.totalMemory() / MIB))
                    .integer("max", "Maximum memory in MiB", () -> (int) (runtime.maxMemory() / MIB))
                    .integer("free", "Memory still available in MiB", () -> (int) ((runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()) / MIB)));
        });
    }

    private static synchronized int getSystemCpuUsage() {
        long now = System.nanoTime();
        if (now - lastCpuSample >= CPU_SAMPLE_INTERVAL) {
            OperatingSystemMXBean os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            double load = os.getCpuLoad();
            systemCpuUsage = load < 0 ? -1 : (int) Math.round(load * 100);
            lastCpuSample = now;
        }
        return systemCpuUsage;
    }

    private static String getGpuRenderer() {
        //? if <1.21.5 {
        return GLFW.glfwGetCurrentContext() == 0 ? "Unknown GPU" : GlDebugInfo.getRenderer();
        //?} else {
        /*var device = RenderSystem.tryGetDevice();
        return device == null ? "Unknown GPU" : device.getRenderer();
        *///?}
    }

    private static int getCpuUsage() {
        OperatingSystemMXBean os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        double load = os.getProcessCpuLoad();
        return load < 0 ? 0 : (int) Math.round(load * 100);
    }

    private static int getGpuUsage(MinecraftClient client) {
        //? if <1.21.9 {
        if (GlTimer.getInstance().isEmpty()) return -1;
        //?} else {
        /*if (GlTimer.getInstance() == null) return -1;
        *///?}
        double usage = client.getGpuUtilizationPercentage();
        if (!Double.isFinite(usage) || usage < 0) return -1;
        return (int) Math.round(Math.min(100, usage));
    }
}
