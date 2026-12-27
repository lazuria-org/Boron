import java.io.*;
import java.nio.file.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

/** Keep the classic agent's ASM private, including references in descriptors and handles. */
public final class Bundle {
    private static final String ASM="org/objectweb/asm/";
    private static final Remapper NAMES=new Remapper(Opcodes.ASM9) {
        @Override public String map(String name) {
            return name.startsWith(ASM) ? "dev/boron/internal/asm/"+name.substring(ASM.length()) : name;
        }
    };

    public static void main(String[] args) throws IOException {
        Path dest=Path.of(args[0]);
        for (int i=1;i<args.length;i++) try (JarFile jar=new JarFile(args[i])) {
            var entries=jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry file=entries.nextElement();
                String name=file.getName();
                if (!name.endsWith(".class") || !name.startsWith(i==1?"dev/boron/":ASM)) continue;
                ClassWriter writer=new ClassWriter(0);
                try (InputStream in=jar.getInputStream(file)) {
                    new ClassReader(in).accept(new ClassRemapper(writer,NAMES),0);
                }
                Path out=dest.resolve(NAMES.map(name));
                Files.createDirectories(out.getParent());
                Files.write(out,writer.toByteArray(),StandardOpenOption.CREATE_NEW);
            }
        }
    }
}
