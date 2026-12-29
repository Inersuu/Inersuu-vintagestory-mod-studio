package at.vintagestory.modelcreator.modstudio.codegen;

import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Generates clean .NET 10 / Vintage Story 1.22.7 C# code-mod scaffolding inside a ModWorkspace's {@code src/} folder.
 */
public final class CSharpScaffoldGenerator {

    public static final String DEFAULT_VS_GAME_PATH = "F:\\Games\\VintageStory";

    private CSharpScaffoldGenerator() {
    }

    /**
     * Converts a mod id or identifier (e.g. {@code my_cool_mod}) into a valid C# PascalCase identifier ({@code MyCoolMod}).
     */
    public static String toPascalCase(String modId) {
        if (modId == null || modId.isBlank()) {
            return "MyMod";
        }
        String[] parts = modId.trim().split("[^a-zA-Z0-9]+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        if (sb.length() == 0) {
            return "MyMod";
        }
        if (Character.isDigit(sb.charAt(0))) {
            sb.insert(0, "Mod");
        }
        return sb.toString();
    }

    /**
     * Generates a Vintage Story 1.22.7 (.NET 10) SDK-style {@code .csproj} file.
     */
    public static String generateCsproj(String modId, String vsGamePath) {
        String pascal = toPascalCase(modId);
        String resolvedGamePath = (vsGamePath == null || vsGamePath.isBlank())
                ? DEFAULT_VS_GAME_PATH
                : trimTrailingSeparators(vsGamePath.trim());
        String escapedGamePath = escapeXml(resolvedGamePath);

        return """
                <Project Sdk="Microsoft.NET.Sdk">

                  <PropertyGroup>
                    <TargetFramework>net10.0</TargetFramework>
                    <AppendTargetFrameworkToOutputPath>false</AppendTargetFrameworkToOutputPath>
                    <OutputPath>bin\\$(Configuration)\\mods\\mod</OutputPath>
                    <RootNamespace>%s</RootNamespace>
                    <AssemblyName>%s</AssemblyName>
                    <LangVersion>latest</LangVersion>
                    <VINTAGE_STORY Condition="'$(VINTAGE_STORY)' == ''">%s</VINTAGE_STORY>
                  </PropertyGroup>

                  <ItemGroup>
                    <Reference Include="VintagestoryAPI">
                      <HintPath>$(VINTAGE_STORY)\\VintagestoryAPI.dll</HintPath>
                      <Private>false</Private>
                    </Reference>
                    <Reference Include="VintagestoryLib">
                      <HintPath>$(VINTAGE_STORY)\\VintagestoryLib.dll</HintPath>
                      <Private>false</Private>
                    </Reference>
                    <Reference Include="VSSurvivalMod">
                      <HintPath>$(VINTAGE_STORY)\\Mods\\VSSurvivalMod.dll</HintPath>
                      <Private>false</Private>
                    </Reference>
                    <Reference Include="VSEssentials">
                      <HintPath>$(VINTAGE_STORY)\\Mods\\VSEssentials.dll</HintPath>
                      <Private>false</Private>
                    </Reference>
                  </ItemGroup>

                </Project>
                """.formatted(pascal, pascal, escapedGamePath);
    }

    /**
     * Generates a Vintage Story {@code ModSystem} entry point class.
     */
    public static String generateModSystem(String namespaceName, String className) {
        String ns = toPascalCase(namespaceName);
        String cls = sanitizeClassName(className, ns + "ModSystem");
        return """
                using Vintagestory.API.Client;
                using Vintagestory.API.Common;
                using Vintagestory.API.Server;

                namespace %s
                {
                    public class %s : ModSystem
                    {
                        public override void Start(ICoreAPI api)
                        {
                            base.Start(api);
                            api.Logger.Notification("[%s] Loaded on side: {0}", api.Side);

                            // Register custom classes here:
                            // api.RegisterItemClass("%s.CustomItem", typeof(CustomItem));
                            // api.RegisterBlockClass("%s.CustomBlock", typeof(CustomBlock));
                            // api.RegisterBlockEntityClass("%s.CustomBlockEntity", typeof(CustomBlockEntity));
                        }

                        public override void StartServerSide(ICoreServerAPI api)
                        {
                            base.StartServerSide(api);
                        }

                        public override void StartClientSide(ICoreClientAPI api)
                        {
                            base.StartClientSide(api);
                        }
                    }
                }
                """.formatted(ns, cls, ns, ns, ns, ns);
    }

    /**
     * Generates a custom {@code Item} subclass overriding {@code OnHeldInteractStart}.
     */
    public static String generateCustomItem(String namespaceName, String className) {
        String ns = toPascalCase(namespaceName);
        String cls = sanitizeClassName(className, "CustomItem");
        return """
                using Vintagestory.API.Common;

                namespace %s
                {
                    public class %s : Item
                    {
                        public override void OnHeldInteractStart(
                            ItemSlot slot,
                            EntityAgent byEntity,
                            BlockSelection blockSel,
                            EntitySelection entitySel,
                            bool firstEvent,
                            ref EnumHandHandling handling)
                        {
                            if (byEntity?.World?.Side == EnumAppSide.Server)
                            {
                                // Server-side held item interaction logic
                            }

                            handling = EnumHandHandling.PreventDefault;
                            base.OnHeldInteractStart(slot, byEntity, blockSel, entitySel, firstEvent, ref handling);
                        }
                    }
                }
                """.formatted(ns, cls);
    }

    /**
     * Generates a custom {@code Block} subclass overriding {@code OnBlockInteractStart}.
     */
    public static String generateCustomBlock(String namespaceName, String className) {
        String ns = toPascalCase(namespaceName);
        String cls = sanitizeClassName(className, "CustomBlock");
        return """
                using Vintagestory.API.Common;

                namespace %s
                {
                    public class %s : Block
                    {
                        public override bool OnBlockInteractStart(
                            IWorldAccessor world,
                            IPlayer byPlayer,
                            BlockSelection blockSel)
                        {
                            if (world.Side == EnumAppSide.Server && byPlayer != null)
                            {
                                // Server-side block interaction logic
                            }

                            return base.OnBlockInteractStart(world, byPlayer, blockSel);
                        }
                    }
                }
                """.formatted(ns, cls);
    }

    /**
     * Generates a custom {@code BlockEntity} subclass overriding {@code Initialize},
     * {@code ToTreeAttributes}, and {@code FromTreeAttributes}.
     */
    public static String generateBlockEntity(String namespaceName, String className) {
        String ns = toPascalCase(namespaceName);
        String cls = sanitizeClassName(className, "CustomBlockEntity");
        return """
                using Vintagestory.API.Common;
                using Vintagestory.API.Datastructures;

                namespace %s
                {
                    public class %s : BlockEntity
                    {
                        private int customState;

                        public override void Initialize(ICoreAPI api)
                        {
                            base.Initialize(api);
                        }

                        public override void ToTreeAttributes(ITreeAttribute tree)
                        {
                            base.ToTreeAttributes(tree);
                            tree.SetInt("customState", customState);
                        }

                        public override void FromTreeAttributes(ITreeAttribute tree, IWorldAccessor worldAccessForResolve)
                        {
                            base.FromTreeAttributes(tree, worldAccessForResolve);
                            customState = tree.GetInt("customState", 0);
                        }
                    }
                }
                """.formatted(ns, cls);
    }

    /**
     * Scaffolds a .NET 10 C# code-mod project inside {@code workspace.getRootDir().resolve("src")},
     * writing {@code <Pascal>.csproj} and {@code <Pascal>ModSystem.cs}, and updating {@code modinfo.json}
     * type to {@code "code"}.
     */
    public static List<Path> scaffoldProject(ModWorkspace workspace, String vsGamePath) throws IOException {
        if (workspace == null) {
            throw new IllegalArgumentException("ModWorkspace cannot be null");
        }
        Path srcDir = workspace.getRootDir().resolve("src");
        Files.createDirectories(srcDir);

        String modId = workspace.getModId();
        String pascal = toPascalCase(modId);

        List<Path> created = new ArrayList<>();

        Path csprojPath = srcDir.resolve(pascal + ".csproj");
        Files.writeString(csprojPath, generateCsproj(modId, vsGamePath), StandardCharsets.UTF_8);
        created.add(csprojPath);

        String modSystemClass = pascal + "ModSystem";
        Path modSystemPath = srcDir.resolve(modSystemClass + ".cs");
        if (!Files.exists(modSystemPath)) {
            Files.writeString(modSystemPath, generateModSystem(pascal, modSystemClass), StandardCharsets.UTF_8);
            created.add(modSystemPath);
        }

        workspace.getModInfo().setType("code");
        workspace.saveModInfo();

        return created;
    }

    /**
     * Creates a new C# source file of kind {@code Item}, {@code Block}, {@code BlockEntity}, or {@code ModSystem}
     * inside {@code workspace.getRootDir().resolve("src")}.
     */
    public static Path createClassFile(ModWorkspace workspace, String kind, String className) throws IOException {
        if (workspace == null) {
            throw new IllegalArgumentException("ModWorkspace cannot be null");
        }
        Path srcDir = workspace.getRootDir().resolve("src");
        Files.createDirectories(srcDir);

        String namespaceName = toPascalCase(workspace.getModId());
        String normalizedKind = kind == null ? "" : kind.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+", "");

        String cleanClassName;
        String source;
        switch (normalizedKind) {
            case "item" -> {
                cleanClassName = sanitizeClassName(className, "CustomItem");
                source = generateCustomItem(namespaceName, cleanClassName);
            }
            case "block" -> {
                cleanClassName = sanitizeClassName(className, "CustomBlock");
                source = generateCustomBlock(namespaceName, cleanClassName);
            }
            case "blockentity" -> {
                cleanClassName = sanitizeClassName(className, "CustomBlockEntity");
                source = generateBlockEntity(namespaceName, cleanClassName);
            }
            case "modsystem" -> {
                cleanClassName = sanitizeClassName(className, namespaceName + "ModSystem");
                source = generateModSystem(namespaceName, cleanClassName);
            }
            default -> throw new IllegalArgumentException("Unsupported C# class kind: " + kind);
        }

        Path targetFile = srcDir.resolve(cleanClassName + ".cs");
        Files.writeString(targetFile, source, StandardCharsets.UTF_8);
        return targetFile;
    }

    /**
     * Finds the primary {@code .csproj} file in {@code workspace.getRootDir().resolve("src")}, if present.
     */
    public static Optional<Path> findCsproj(ModWorkspace workspace) {
        if (workspace == null) {
            return Optional.empty();
        }
        Path srcDir = workspace.getRootDir().resolve("src");
        if (!Files.isDirectory(srcDir)) {
            return Optional.empty();
        }
        Path preferred = srcDir.resolve(toPascalCase(workspace.getModId()) + ".csproj");
        if (Files.isRegularFile(preferred)) {
            return Optional.of(preferred);
        }
        try (Stream<Path> stream = Files.list(srcDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csproj"))
                    .sorted(Comparator.comparing(Path::toString))
                    .findFirst();
        } catch (IOException ignored) {
            return Optional.empty();
        }
    }

    private static String sanitizeClassName(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim();
        if (trimmed.toLowerCase(Locale.ROOT).endsWith(".cs")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }
        return toPascalCase(trimmed);
    }

    private static String trimTrailingSeparators(String path) {
        String s = path;
        while (s.length() > 3 && (s.endsWith("\\") || s.endsWith("/"))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String escapeXml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
