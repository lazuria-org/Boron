package dev.boron;

import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Generate a private overlay from the effective game classes. Never load input code. */
public final class Installer {
    private Installer() {}

    private static final String CLIENT = "net/minecraft/client/Minecraft.class";
    private static final String SERVER = "net/minecraft/server/MinecraftServer.class";
    private static final String[] MODS = {"ModLoader.class","ModLoaderMp.class","forge/MinecraftForge.class"};

    private static final class Inputs implements Closeable {
        final List<JarFile> opened=new ArrayList<>();
        final JarFile[] layers=new JarFile[4];

        void add(File file) throws IOException {
            JarFile jar=new JarFile(file);
            opened.add(jar);
            for (String id:new String[]{"dev/boron/Renderer.class","dev/boron/ChunkIndex.class",
                    "fabric.mod.json","net/fabricmc/loader/api/FabricLoader.class","lazuria/api/Adapter.class","META-INF/boron.local"})
                if (jar.getEntry(id)!=null) throw new IOException("Not a clean Classic input: "+file.getName());
            int slot=-1;
            if (jar.getEntry(CLIENT)!=null || jar.getEntry(SERVER)!=null) slot=0;
            else for (int i=0;i<MODS.length;i++) if (jar.getEntry(MODS[i])!=null) slot=i+1;
            if (slot<0) throw new IOException("Unrecognized game or mod archive: "+file.getName());
            if (layers[slot]!=null) throw new IOException("Two archives for the same layer: "+file.getName());
            layers[slot]=jar;
        }

        JarFile owner(String key) {
            for (int i=layers.length-1;i>=0;i--)
                if (layers[i]!=null && layers[i].getEntry(key)!=null) return layers[i];
            return null;
        }

        @Override public void close() throws IOException {
            IOException error=null;
            for (JarFile jar:opened) try { jar.close(); } catch (IOException e) { error=e; }
            if (error!=null) throw error;
        }
    }

    private static byte[] read(JarFile jar,String key) throws IOException {
        if (jar==null) throw new IOException("Missing input "+key);
        JarEntry entry=jar.getJarEntry(key);
        if (entry==null || entry.getSize()<=0 || entry.getSize()>2*1024*1024)
            throw new IOException("Invalid entry "+key);
        byte[] bytes=new byte[(int)entry.getSize()];
        try (DataInputStream in=new DataInputStream(jar.getInputStream(entry))) {
            in.readFully(bytes);
            if (in.read()!=-1) throw new IOException("Size mismatch in "+key);
        }
        return bytes;
    }

    private static void entry(JarOutputStream out,String path,byte[] bytes) throws IOException {
        JarEntry file=new JarEntry(path);
        file.setTime(1577836800000L);
        out.putNextEntry(file);
        out.write(bytes);
        out.closeEntry();
    }

    private static void runtime(JarOutputStream out) throws Exception {
        File self=new File(Installer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (JarFile jar=new JarFile(self)) {
            Enumeration<JarEntry> entries=jar.entries();
            while (entries.hasMoreElements()) {
                String name=entries.nextElement().getName();
                if (!name.startsWith("dev/boron/") || !name.endsWith(".class")) continue;
                String simple=name.substring("dev/boron/".length());
                if (simple.contains("/") || simple.contains("Patch") || simple.startsWith("Classic")
                        || simple.startsWith("Installer")) continue;
                entry(out,name,read(jar,name));
            }
        }
    }

    static String create(File[] files,Path target) throws Exception {
        Path dest=target.toAbsolutePath().normalize();
        if (!dest.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) throw new IOException("Select a .jar output");
        if (Files.exists(dest,LinkOption.NOFOLLOW_LINKS)) throw new IOException("Pick a new output name. No files were replaced.");
        try (Inputs in=new Inputs()) {
            for (File f:files) in.add(f.getCanonicalFile());
            JarFile base=in.layers[0];
            if (base==null) throw new IOException("Include the Beta 1.7.3 game JAR.");
            boolean client=base.getEntry(CLIENT)!=null;
            if (client==(base.getEntry(SERVER)!=null) ||
                    !Classic.beta(new ByteArrayInputStream(read(base,client ? CLIENT : SERVER))))
                throw new IOException("Expected a single Beta 1.7.3 client or server.");
            boolean ml=in.owner(MODS[0])!=null, mp=in.owner(MODS[1])!=null, forge=in.owner(MODS[2])!=null;
            if ((mp || forge) && !ml) throw new IOException("Include the installed ModLoader layer.");
            if (forge && !mp) throw new IOException("Include the installed ModLoaderMP layer for Forge.");
            if (!client && ml) throw new IOException("Only the original dedicated server is supported.");
            for (int i=0;i<MODS.length;i++) {
                if (in.layers[i+1]==null) continue;
                for (int j=0;j<in.layers.length;j++)
                    if (j!=i+1 && in.layers[j]!=null && in.layers[j].getEntry(MODS[i])!=null)
                        throw new IOException("Duplicate layer "+MODS[i]+". Use the merged client or separate layers.");
            }
            Classic plan=new Classic(client,ml,true);
            Map<String,byte[]> changes=new TreeMap<>();
            for (String id:plan.targets()) {
                if (ml && ("ok".equals(id) || (!forge && !"dr".equals(id) && !"qj".equals(id)))) continue;
                String path=id+".class";
                byte[] b=plan.apply(id,read(in.owner(path),path));
                if (b!=null) changes.put(path,b);
            }
            if (client) {
                require(changes,"qj","dr");
                if (!ml) require(changes,"ok");
                if (!ml || forge) require(changes,"dk","tg","n","nw");
            } else require(changes,"jx","he","jb");
            Manifest manifest=new Manifest();
            Attributes attrs=manifest.getMainAttributes();
            attrs.putValue("Manifest-Version","1.0");
            if (!client) {
                attrs.putValue("Main-Class","net.minecraft.server.MinecraftServer");
                attrs.putValue("Class-Path",dest.getParent().toUri().relativize(new File(base.getName()).toURI()).toASCIIString());
            }
            Path tmp=Files.createTempFile(dest.getParent(),".boron-", ".tmp");
            try {
                try (JarOutputStream out=new JarOutputStream(Files.newOutputStream(tmp),manifest)) {
                    runtime(out);
                    for (Map.Entry<String,byte[]> e:changes.entrySet()) entry(out,e.getKey(),e.getValue());
                    entry(out,"META-INF/boron.local",("Private local overlay. Do not distribute.\n"+
                            changes.keySet()+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                Files.move(tmp,dest);
            } finally { Files.deleteIfExists(tmp); }
            return client ? "Add this local JarMod last, after the selected layers. Keep it outside mods/."
                : "Run this JAR with Java 8 instead of the server JAR. Keep the original in place.";
        }
    }

    private static void require(Map<String,byte[]> changed,String... ids) throws IOException {
        for (String id:ids) if (!changed.containsKey(id+".class"))
            throw new IOException("Unsupported class "+id+". No overlay was written.");
    }

    private static void window() {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) { /* use Swing's default */ }
        JFileChooser picker=new JFileChooser();
        picker.setFileFilter(new FileNameExtensionFilter("Game and mod archives","jar","zip"));
        picker.setMultiSelectionEnabled(true);
        picker.setDialogTitle("Boron Classic  /  Beta 1.7.3");
        JPanel header=new JPanel(new BorderLayout());
        header.setBorder(BorderFactory.createEmptyBorder(6,4,14,4));
        header.add(new JLabel("<html><h2>Build a private JarMod</h2>Select the game JAR and any installed ModLoader, ModLoaderMP and Forge archives.<br>"
                +"Use Ctrl or Command for multiple files. You can also select a merged client or the original server.<br>"
                +"The original files stay untouched. Share only the installer.</html>"));
        JPanel panel=new JPanel(new BorderLayout());
        panel.add(header,BorderLayout.NORTH);
        panel.add(picker,BorderLayout.CENTER);
        Set<File> added=new LinkedHashSet<>();
        JPanel layers=new JPanel(new BorderLayout(10,0));
        JButton add=new JButton("Add from this folder");
        JButton clear=new JButton("Clear");
        JLabel label=new JLabel("For files in different folders, add each selection before browsing.");
        add.addActionListener(event -> {
            Collections.addAll(added,picker.getSelectedFiles());
            label.setText(added.size()+" saved. Browse for more or choose Prepare.");
            label.setToolTipText(added.toString());
        });
        clear.addActionListener(event -> {
            added.clear();
            picker.setSelectedFiles(new File[0]);
            label.setText("Selection cleared.");
            label.setToolTipText(null);
        });
        layers.add(add,BorderLayout.WEST);
        layers.add(label,BorderLayout.CENTER);
        layers.add(clear,BorderLayout.EAST);
        panel.add(layers,BorderLayout.SOUTH);
        JFrame frame=new JFrame("Boron Classic  /  Beta 1.7.3");
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        picker.setApproveButtonText("Prepare…");
        picker.addActionListener(event -> {
            if (!JFileChooser.APPROVE_SELECTION.equals(event.getActionCommand())) { frame.dispose(); return; }
            File[] files=picker.getSelectedFiles();
            if (files.length==0 && picker.getSelectedFile()!=null) files=new File[]{picker.getSelectedFile()};
            Set<File> all=new LinkedHashSet<>(added);
            Collections.addAll(all,files);
            if (all.isEmpty()) return;
            JFileChooser save=new JFileChooser(picker.getCurrentDirectory());
            save.setDialogTitle("Choose a new file for this installation");
            save.setSelectedFile(new File(picker.getCurrentDirectory(),"boron-local.jar"));
            if (save.showSaveDialog(frame)!=JFileChooser.APPROVE_OPTION) return;
            try {
                Path output=save.getSelectedFile().toPath();
                String action=create(all.toArray(new File[0]),output);
                JOptionPane.showMessageDialog(frame,output+"\n"+action+"\nOnly for this installation. Regenerate after a change to the base or mods.",
                        "Boron is ready",JOptionPane.INFORMATION_MESSAGE);
                frame.dispose();
            } catch (Exception e) {
                JOptionPane.showMessageDialog(frame,e.toString(),"Could not prepare Boron",JOptionPane.ERROR_MESSAGE);
            }
        });
        frame.setContentPane(panel);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    public static void main(String[] args) throws Exception {
        if (args.length==0 && !GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeLater(Installer::window);
            return;
        }
        if (args.length<3 || !"prepare".equals(args[0]))
            throw new IllegalArgumentException("prepare NEW.jar GAME.jar [MODLOADER.zip MODLOADERMP.zip FORGE.zip]");
        File[] files=new File[args.length-2];
        for (int i=0;i<files.length;i++) files[i]=new File(args[i+2]);
        System.out.println(create(files,Paths.get(args[1])));
    }
}
