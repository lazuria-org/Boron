package dev.boron;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Classic prepares a separate file. The launcher owns the installation. */
final class InstallerWindow {
    private final JFrame frame=new JFrame("Boron Classic Installer");
    private final JTextField game=new JTextField(23);
    private final JPanel files=new JPanel(new GridLayout(0,1,0,6));
    private final Set<File> mods=new LinkedHashSet<>();
    private final Font font=game.getFont().deriveFont(Math.max(13f,game.getFont().getSize2D()));
    private final int unit=font.getSize();
    private File directory;

    static void open() {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) { /* use Swing's default */ }
        new InstallerWindow().show();
    }

    private void show() {
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.setIconImages(java.util.Arrays.asList(cube(16),cube(32),cube(64)));
        frame.setResizable(false);

        JPanel intro=new JPanel(new BorderLayout(0,unit-3));
        JLabel title=new JLabel("Boron Classic");
        title.setFont(font.deriveFont(Font.BOLD,unit*1.8f));
        JLabel version=new JLabel("for Minecraft Beta 1.7.3");
        version.setFont(font.deriveFont(Font.BOLD));
        JPanel name=new JPanel(new BorderLayout(0,1));
        name.add(title,BorderLayout.NORTH);
        name.add(version,BorderLayout.SOUTH);
        JPanel brand=new JPanel(new FlowLayout(FlowLayout.CENTER,unit,0));
        brand.add(new JLabel(new ImageIcon(cube(unit*4))));
        brand.add(name);
        intro.add(brand,BorderLayout.NORTH);
        JLabel note=new JLabel("<html>Choose a client or server JAR. Your original file stays intact.<br>"
                +"Use <b>Add mods</b> to include ModLoader, ModLoaderMP or Forge.</html>");
        note.setFont(font.deriveFont(unit+1f));
        intro.add(note,BorderLayout.SOUTH);

        game.setFont(font);
        game.setToolTipText("Browse for your Beta 1.7.3 JAR or paste its path here.");
        files.add(row("Game JAR",game,button("Browse…",this::browse)));
        JButton create=button("Create JAR…",this::save);
        JButton cancel=button("Cancel",frame::dispose);
        JPanel actions=new JPanel(new GridLayout(1,3,unit,0));
        actions.add(create);
        actions.add(button("Add mods…",this::addMods));
        actions.add(cancel);
        actions.setBorder(BorderFactory.createEmptyBorder(5,0,0,0));

        JPanel body=new JPanel(new BorderLayout(0,unit+3));
        int margin=unit*2-2;
        body.setBorder(BorderFactory.createEmptyBorder(margin,margin,margin-3,margin));
        body.add(intro,BorderLayout.NORTH);
        body.add(files,BorderLayout.CENTER);
        body.add(actions,BorderLayout.SOUTH);
        frame.setContentPane(body);
        frame.getRootPane().setDefaultButton(create);
        frame.getRootPane().registerKeyboardAction(e -> frame.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private JButton button(String text,Runnable action) {
        JButton button=new JButton(text);
        button.setFont(font);
        Dimension size=button.getPreferredSize();
        button.setPreferredSize(new Dimension(size.width,Math.max(size.height,unit*2+4)));
        button.addActionListener(e -> action.run());
        return button;
    }

    private JPanel row(String label,JTextField path,JButton action) {
        JPanel panel=new JPanel(new GridBagLayout());
        JLabel caption=new JLabel(label);
        caption.setLabelFor(path);
        caption.setFont(font);
        caption.setPreferredSize(new Dimension(unit*5,caption.getPreferredSize().height));
        action.setPreferredSize(new Dimension(Math.max(unit*7,action.getPreferredSize().width),unit*2+4));
        panel.add(caption);
        GridBagConstraints field=new GridBagConstraints();
        field.weightx=1;
        field.fill=GridBagConstraints.HORIZONTAL;
        field.insets=new Insets(0,8,0,8);
        panel.add(path,field);
        panel.add(action);
        return panel;
    }

    private JFileChooser chooser(String title,boolean archives) {
        JFileChooser picker=new JFileChooser(directory);
        picker.setDialogTitle(title);
        picker.setFileFilter(archives ? new FileNameExtensionFilter("Mod archives","jar","zip")
                : new FileNameExtensionFilter("Java archives","jar"));
        return picker;
    }

    private void browse() {
        JFileChooser picker=chooser("Select a Minecraft Beta 1.7.3 JAR",false);
        if (picker.showOpenDialog(frame)!=JFileChooser.APPROVE_OPTION) return;
        directory=picker.getCurrentDirectory();
        game.setText(picker.getSelectedFile().getAbsolutePath());
        game.setCaretPosition(game.getText().length());
    }

    private void addMods() {
        JFileChooser picker=chooser("Select ModLoader, ModLoaderMP or Forge",true);
        picker.setMultiSelectionEnabled(true);
        if (picker.showOpenDialog(frame)!=JFileChooser.APPROVE_OPTION) return;
        Set<File> selected=new LinkedHashSet<>(mods);
        java.util.Collections.addAll(selected,picker.getSelectedFiles());
        if (picker.getSelectedFiles().length==0 && picker.getSelectedFile()!=null) selected.add(picker.getSelectedFile());
        if (selected.size()>3) {
            error("Choose at most one archive each for ModLoader, ModLoaderMP and Forge.");
            return;
        }
        directory=picker.getCurrentDirectory();
        for (File file:selected) {
            if (!mods.add(file)) continue;
            JTextField name=new JTextField(file.getName(),23);
            name.setFont(font);
            name.setEditable(false);
            name.setToolTipText(file.getAbsolutePath());
            JButton remove=button("Remove",() -> {
                mods.remove(file);
                files.remove(name.getParent());
                frame.pack();
            });
            files.add(row("Mod",name,remove));
        }
        frame.pack();
    }

    private void save() {
        if (game.getText().trim().isEmpty()) browse();
        if (game.getText().trim().isEmpty()) return;
        File base=new File(game.getText().trim()).getAbsoluteFile();
        if (!base.isFile()) {
            error("Choose an existing client or server JAR.");
            return;
        }
        JFileChooser picker=chooser("Save your local Boron JAR",false);
        picker.setSelectedFile(new File(base.getParentFile(),"boron-local.jar"));
        if (picker.showSaveDialog(frame)!=JFileChooser.APPROVE_OPTION) return;
        File out=picker.getSelectedFile();
        File[] inputs=new File[mods.size()+1];
        inputs[0]=base;
        int i=1;
        for (File mod:mods) inputs[i++]=mod;
        try {
            String action=Installer.create(inputs,out.toPath());
            JOptionPane.showMessageDialog(frame,out.getName()+" is ready.\n"+action+
                    "\nKeep this file private. Create a new one after changing the game or mods.",
                    "Boron Classic",JOptionPane.INFORMATION_MESSAGE);
            frame.dispose();
        } catch (Exception e) {
            error(e.getMessage()==null ? "Check the selected files and try again." : e.getMessage());
        }
    }

    private void error(String message) {
        JOptionPane.showMessageDialog(frame,message,"Boron Classic",JOptionPane.ERROR_MESSAGE);
    }

    private static BufferedImage cube(int size) {
        BufferedImage image=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(size/48.0,size/48.0);
        g.setColor(new Color(0x11766F));
        g.fillPolygon(new int[]{3,24,45,45,24,3},new int[]{12,1,12,36,47,36},6);
        g.setColor(new Color(0x43C9AE));
        g.fillPolygon(new int[]{3,24,45,24},new int[]{12,1,12,23},4);
        g.setColor(new Color(0x149E8E));
        g.fillPolygon(new int[]{3,24,24,3},new int[]{12,23,47,36},4);
        g.dispose();
        return image;
    }
}
