package at.vintagestory.modelcreator.modstudio.project;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Packages a ModWorkspace as a Vintage Story .zip mod or deploys it to the Mods folder for testing.
 */
public class ModExporter {

    private static final Set<String> EXCLUDED_TOP_LEVEL = Set.of(
            ".git", ".gradle", ".idea", ".vscode", "build", "bin", "obj", "out"
    );

    private static final List<String> DLL_CANDIDATE_DIRS = List.of(
            "src/bin/Release/mods/mod",
            "src/bin/Debug/mods/mod",
            "bin/Release/mods/mod",
            "bin/Debug/mods/mod"
    );

    private static final Set<String> EXCLUDED_DLL_NAMES = Set.of(
            "0harmony.dll",
            "protobuf-net.dll",
            "newtonsoft.json.dll",
            "cairo-sharp.dll"
    );

    public Path exportZip(ModWorkspace workspace, Path targetZip) throws IOException {
        Path root = workspace.getRootDir();
        Path parent = targetZip.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        List<Path> compiledDlls = findCompiledDlls(root);
        boolean excludeSrc = !compiledDlls.isEmpty();

        try (OutputStream fos = Files.newOutputStream(targetZip);
             ZipOutputStream zos = new ZipOutputStream(fos);
             Stream<Path> walk = Files.walk(root)) {

            for (Path p : walk.sorted(Comparator.comparing(Path::toString)).toList()) {
                if (p.equals(root)) continue;
                Path rel = root.relativize(p);
                if (isExcluded(rel, excludeSrc)) continue;
                if (Files.isDirectory(p)) continue;

                String entryName = rel.toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(entryName));
                Files.copy(p, zos);
                zos.closeEntry();
            }

            for (Path dll : compiledDlls) {
                String entryName = dll.getFileName().toString();
                zos.putNextEntry(new ZipEntry(entryName));
                Files.copy(dll, zos);
                zos.closeEntry();
            }
        }
        return targetZip;
    }

    public Path deployToModsFolder(ModWorkspace workspace, Path modsFolder) throws IOException {
        Files.createDirectories(modsFolder);
        String folderName = workspace.getModId() + "_dev";
        Path targetDir = modsFolder.resolve(folderName);

        if (Files.exists(targetDir)) {
            deleteRecursively(targetDir);
        }
        Files.createDirectories(targetDir);

        Path root = workspace.getRootDir();
        List<Path> compiledDlls = findCompiledDlls(root);
        boolean excludeSrc = !compiledDlls.isEmpty();

        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.toList()) {
                if (p.equals(root)) continue;
                Path rel = root.relativize(p);
                if (isExcluded(rel, excludeSrc)) continue;
                Path dst = targetDir.resolve(rel);
                if (Files.isDirectory(p)) {
                    Files.createDirectories(dst);
                } else {
                    if (dst.getParent() != null) {
                        Files.createDirectories(dst.getParent());
                    }
                    Files.copy(p, dst, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }

        for (Path dll : compiledDlls) {
            Files.copy(dll, targetDir.resolve(dll.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        }
        return targetDir;
    }

    private List<Path> findCompiledDlls(Path root) throws IOException {
        for (String relDir : DLL_CANDIDATE_DIRS) {
            Path dir = root.resolve(relDir.replace('/', root.getFileSystem().getSeparator().charAt(0)));
            if (!Files.isDirectory(dir)) {
                continue;
            }
            List<Path> found = new ArrayList<>();
            try (Stream<Path> stream = Files.list(dir)) {
                for (Path p : stream.sorted(Comparator.comparing(Path::toString)).toList()) {
                    if (!Files.isRegularFile(p)) continue;
                    String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (!name.endsWith(".dll")) continue;
                    if (isFrameworkDll(name)) continue;
                    found.add(p);
                }
            }
            if (!found.isEmpty()) {
                return found;
            }
        }
        return List.of();
    }

    private boolean isFrameworkDll(String lowerName) {
        return lowerName.startsWith("vintagestory")
                || lowerName.startsWith("vs")
                || EXCLUDED_DLL_NAMES.contains(lowerName);
    }

    private boolean isExcluded(Path rel, boolean excludeSrc) {
        if (rel.getNameCount() == 0) return true;
        String first = rel.getName(0).toString();
        if (EXCLUDED_TOP_LEVEL.contains(first)) return true;
        if ("src".equalsIgnoreCase(first)) {
            if (excludeSrc) {
                return true;
            }
            for (int i = 1; i < rel.getNameCount(); i++) {
                String seg = rel.getName(i).toString().toLowerCase(Locale.ROOT);
                if ("bin".equals(seg) || "obj".equals(seg)) {
                    return true;
                }
            }
        }
        String fileName = rel.getFileName().toString().toLowerCase(Locale.ROOT);
        return fileName.endsWith(".zip") || fileName.equals(".ds_store") || fileName.equals("thumbs.db");
    }

    private void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
