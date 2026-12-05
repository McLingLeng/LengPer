package org.lengper.server;

import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.FolderRepositorySource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackDetector;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.validation.DirectoryValidator;
import net.minecraft.world.level.validation.ForbiddenSymlinkInfo;
import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.runtime.LengPerMioEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * LengPer 26.2 虚拟数据包自动挂载器：
 * <p>
 * 自动扫描每个已加载澪式插件（{@code *.mio.jar}）中的 {@code data/} 目录，并将其原生挂载至 Minecraft 26.2
 * {@code PackRepository}（与 Paper {@code PaperDatapackRegistrar} 无缝集成）。
 * <br>由此原生解锁：自定义世界生成、生物群系、维度、战利品表、物品/方块标签、进度、以及 Minecraft 26.2 数据驱动附魔。
 */
public final class LengPerVirtualDataPackMount {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-DataPack");
    private static final Path CACHE_DIR = Path.of("config", "lengper-cache", "datapacks");
    private static final List<String> MOUNTED_PACK_IDS = new CopyOnWriteArrayList<>();

    /** Minecraft 26.2 原生数据包格式（与 Paper 26.2 内置 datapack 一致：max_format=107, min_format=[107, 1]） */
    private static final String MC_262_PACK_MCMETA_TEMPLATE = """
        {
          "pack": {
            "description": "LengPer Mio Virtual DataPack (%s)",
            "max_format": 107,
            "min_format": [107, 1]
          }
        }
        """;

    private LengPerVirtualDataPackMount() {
    }

    public static List<String> getMountedPackIds() {
        return List.copyOf(MOUNTED_PACK_IDS);
    }

    /**
     * 由 {@code PaperDatapackRegistrar} 构造期调用：将所有含 {@code data/} 目录的 {@code .mio.jar} 挂载为自动启用的内置数据包。
     */
    public static void discoverAndMount(
        final DirectoryValidator validator,
        final Map<String, Pack> discoveredPacks,
        final LengPerMioEngine engine
    ) {
        if (engine == null || discoveredPacks == null) {
            return;
        }
        MOUNTED_PACK_IDS.clear();
        final PackDetector<Pack.ResourcesSupplier> detector = new FolderRepositorySource.FolderPackDetector(validator);

        for (final MioPluginContainer container : engine.getPlugins()) {
            final Path jarPath = container.sourcePath();
            if (jarPath == null || !Files.isRegularFile(jarPath)) {
                continue;
            }
            try {
                final InspectResult inspect = inspectJarDataPack(jarPath);
                if (!inspect.hasDataDir()) {
                    continue;
                }
                final Path mountPath = inspect.hasPackMcmeta()
                    ? jarPath
                    : synthesizePackZip(container.id(), jarPath);

                final List<ForbiddenSymlinkInfo> badLinks = new ArrayList<>();
                final Pack.ResourcesSupplier supplier = detector.detectPackResources(mountPath, badLinks);
                if (!badLinks.isEmpty() || supplier == null) {
                    LOGGER.warn("Skipping virtual datapack for Mio plugin '{}': invalid pack resources at {}", container.id(), mountPath);
                    continue;
                }

                final String packId = "lengper-mio/" + container.id();
                final PackLocationInfo info = new PackLocationInfo(
                    packId,
                    PaperAdventure.asVanilla(Component.text("LengPer Mio: " + container.manifest().name())),
                    PackSource.BUILT_IN,
                    Optional.empty()
                );
                final PackSelectionConfig selection = new PackSelectionConfig(true, Pack.Position.TOP, false);
                final Pack pack = Pack.readMetaAndCreate(info, supplier, PackType.SERVER_DATA, selection);
                if (pack != null) {
                    discoveredPacks.put(packId, pack);
                    MOUNTED_PACK_IDS.add(packId);
                    LOGGER.info("Mounted virtual Minecraft 26.2 DataPack '{}' from {}", packId, jarPath.getFileName());
                }
            } catch (Throwable t) {
                LOGGER.error("Failed to mount virtual datapack for Mio plugin '{}'", container.id(), t);
            }
        }
    }

    private record InspectResult(boolean hasDataDir, boolean hasPackMcmeta) {
    }

    private static InspectResult inspectJarDataPack(final Path jarPath) throws IOException {
        boolean hasData = false;
        boolean hasMcmeta = false;
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            final Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                final String name = entries.nextElement().getName();
                if (name.startsWith("data/") && !name.equals("data/")) {
                    hasData = true;
                } else if ("pack.mcmeta".equals(name)) {
                    hasMcmeta = true;
                }
                if (hasData && hasMcmeta) {
                    break;
                }
            }
        }
        return new InspectResult(hasData, hasMcmeta);
    }

    /**
     * 当 {@code .mio.jar} 含 {@code data/} 但未自带 {@code pack.mcmeta} 时，自动合成兼容 MC 26.2 的缓存数据包 zip。
     */
    private static Path synthesizePackZip(final String pluginId, final Path sourceJar) throws IOException {
        Files.createDirectories(CACHE_DIR);
        final Path outZip = CACHE_DIR.resolve(pluginId + "-datapack.zip");
        try (JarFile jar = new JarFile(sourceJar.toFile());
             ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outZip))) {
            zos.putNextEntry(new ZipEntry("pack.mcmeta"));
            zos.write(MC_262_PACK_MCMETA_TEMPLATE.formatted(pluginId).getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            final Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                final JarEntry entry = entries.nextElement();
                if (!entry.isDirectory() && entry.getName().startsWith("data/")) {
                    zos.putNextEntry(new ZipEntry(entry.getName()));
                    try (InputStream in = jar.getInputStream(entry)) {
                        in.transferTo(zos);
                    }
                    zos.closeEntry();
                }
            }
        }
        return outZip;
    }
}
