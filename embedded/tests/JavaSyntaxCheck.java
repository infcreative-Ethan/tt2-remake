import com.sun.source.util.JavacTask;
import javax.tools.*;
import java.io.*;
import java.util.*;

public final class JavaSyntaxCheck {
    public static void main(String[] args) throws IOException {
        if (args.length == 0) throw new IllegalArgumentException("No sources");
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK required");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics,
                Arrays.asList("-proc:none", "--release", "8", "-encoding", "UTF-8"),
                null, files.getJavaFileObjectsFromStrings(Arrays.asList(args)));
            task.parse();
            boolean failed = false;
            for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
                if (d.getKind() == Diagnostic.Kind.ERROR) {
                    System.err.println(d);
                    failed = true;
                }
            }
            if (failed) System.exit(1);
        }
        System.out.println("Java parse OK: " + args.length + " source files (syntax only)");
    }
}
