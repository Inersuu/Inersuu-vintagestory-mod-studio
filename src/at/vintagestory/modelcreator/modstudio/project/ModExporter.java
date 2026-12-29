package at.vintagestory.modelcreator.modstudio.project;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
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

    public Path exportZip(ModWorkspace workspace, Path targetZip) throws IOException {
        Path root = workspace.getRootDir();
        Path parent = targetZip.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        try (OutputStream fos = Files.newOutputStream(targetZip);
             ZipOutputStream zos = new ZipOutputStream(fos);
             Stream<Path> walk = Files.walk(root)) {

            for (Path p : walk.sorted(Comparator.comparing(Path::toString)).toList()) {
                if (p.equals(root)) continue;
                Path rel = root.relativize(p);
                if (isExcluded(rel)) continue;
                if (Files.isDirectory(p)) continue;

                String entryName = rel.toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(entryName));
                Files.copy(p, zos);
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
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.toList()) {
                if (p.equals(root)) continue;
                Path rel = root.relativize(p);
                if (isExcluded(rel)) continue;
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
        return targetDir;
    }

    private boolean isExcluded(Path rel) {
        if (rel.getNameCount() == 0) return true;
        String first = rel.getName(0).toString();
        if (EXCLUDED_TOP_LEVEL.contains(first)) return true;
        if ("src".equalsIgnoreCase(first)) {
            for (int i = 1; i < rel.getNameCount(); i++) {
                String seg = rel.getName(i).toString().toLowerCase();
                if ("bin".equals(seg) || "obj".equals(seg)) {
                    return true;
                }
            }
        }
        String fileName = rel.getFileName().toString().toLowerCase();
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
