package sa.urtv.doctor;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import sa.urtv.doctor.core.Json;

/** the repository's files, for the tests (Gradle passes doctor.root; tools/jvm_test.sh too) */
final class TestFiles {
    private TestFiles() { }

    static File root() {
        String r = System.getProperty("doctor.root");
        if (r != null) return new File(r);
        File f = new File("").getAbsoluteFile();
        while (f != null && !new File(f, "contract").isDirectory()) f = f.getParentFile();
        if (f == null) throw new IllegalStateException("repository root not found");
        return f;
    }

    static String read(String rel) {
        try {
            return new String(Files.readAllBytes(new File(root(), rel).toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static Map<String, Object> json(String rel) { return Json.obj(Json.parse(read(rel))); }

    static List<File> javaSources(String relDir) {
        List<File> out = new ArrayList<>();
        walk(new File(root(), relDir), out);
        return out;
    }

    private static void walk(File d, List<File> out) {
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }

    static String text(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
