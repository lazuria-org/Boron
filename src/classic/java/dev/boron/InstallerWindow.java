package dev.boron;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Classic prepares a separate file. The launcher owns the installation. */
final class InstallerWindow {
    private final JFrame frame=new JFrame("Boron Classic Installer");
    private final JTextField game=new JTextField(23);
    private static final String[] LOADERS={"ModLoader","ModLoaderMP","Forge"};
    private final File[] mods=new File[LOADERS.length];
    private final JTextField[] paths=new JTextField[LOADERS.length];
    private final JButton[] buttons=new JButton[LOADERS.length];
    private final JLabel summary=new JLabel();
    private final Font font=game.getFont().deriveFont(Math.max(13f,game.getFont().getSize2D()));
    private final int unit=font.getSize();
    private File directory;

    static void open(File client) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) { /* use Swing's default */ }
        InstallerWindow window=new InstallerWindow();
        if (client!=null) window.setGame(client);
        window.show();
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
                +"If you use ModLoader, ModLoaderMP or Forge, open <b>Compatibility</b>.</html>");
        note.setFont(font.deriveFont(unit+1f));
        intro.add(note,BorderLayout.SOUTH);

        game.setFont(font);
        game.setToolTipText("Browse for your Beta 1.7.3 JAR or paste its path here.");
        JButton create=button("Create JAR…",this::save);
        JButton cancel=button("Cancel",frame::dispose);
        JPanel actions=new JPanel(new GridLayout(1,3,unit,0));
        actions.add(cancel);
        actions.add(Box.createHorizontalGlue());
        actions.add(create);
        actions.setBorder(BorderFactory.createEmptyBorder(5,0,0,0));

        JPanel body=new JPanel(new BorderLayout(0,unit+3));
        int margin=unit*2-2;
        body.setBorder(BorderFactory.createEmptyBorder(margin,margin,margin-3,margin));
        body.add(intro,BorderLayout.NORTH);
        body.add(inputs(),BorderLayout.CENTER);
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
        int width=caption.getFontMetrics(font).stringWidth("ModLoaderMP")+5;
        caption.setPreferredSize(new Dimension(width,caption.getPreferredSize().height));
        // The Windows theme leaves one transparent pixel above and below a button.
        int trim="Windows".equals(UIManager.getLookAndFeel().getID()) ? 2 : 0;
        int height=path.getPreferredSize().height+trim;
        action.setPreferredSize(new Dimension(Math.max(unit*7,action.getPreferredSize().width),height));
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
        setGame(picker.getSelectedFile());
    }

    private void setGame(File file) {
        directory=file.getAbsoluteFile().getParentFile();
        game.setText(file.getAbsolutePath());
        game.setCaretPosition(game.getText().length());
    }

    private JPanel inputs() {
        JPanel rows=new JPanel(new GridLayout(LOADERS.length,1,0,6));
        for (int i=0;i<LOADERS.length;i++) {
            int slot=i;
            JTextField path=paths[i]=new JTextField(23);
            path.setFont(font);
            path.setEditable(false);
            buttons[i]=button("Browse…",() -> {
                if (mods[slot]==null) select();
                else {
                    mods[slot]=null;
                    refresh();
                }
            });
            rows.add(row(LOADERS[i],path,buttons[i]));
        }
        rows.setVisible(false);
        JToggleButton toggle=new JToggleButton("Compatibility",arrow(false));
        toggle.setSelectedIcon(arrow(true));
        toggle.setFont(font.deriveFont(Font.BOLD));
        toggle.setIconTextGap(7);
        toggle.setContentAreaFilled(false);
        toggle.setRequestFocusEnabled(false);
        toggle.setBorder(BorderFactory.createEmptyBorder(3,1,3,3));
        toggle.setToolTipText("ModLoader, ModLoaderMP and Forge");
        toggle.addActionListener(e -> {
            rows.setVisible(toggle.isSelected());
            frame.pack();
        });
        summary.setFont(font);
        summary.setForeground(new Color(0x586366));
        refresh();
        JPanel header=new JPanel(new BorderLayout(4,0));
        header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        header.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) toggle.doClick();
            }
        });
        header.add(toggle,BorderLayout.WEST);
        header.add(summary,BorderLayout.CENTER);
        JPanel inputs=new JPanel(new BorderLayout(0,unit-2));
        inputs.add(row("JAR",game,button("Browse…",this::browse)),BorderLayout.NORTH);
        inputs.add(header,BorderLayout.CENTER);
        inputs.add(rows,BorderLayout.SOUTH);
        return inputs;
    }

    private static Icon arrow(boolean down) {
        BufferedImage image=new BufferedImage(10,10,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x11766F));
        if (down) g.rotate(Math.PI/2,5,5);
        g.fillPolygon(new int[]{2,9,2},new int[]{0,5,10},3);
        g.dispose();
        return new ImageIcon(image);
    }

    private void refresh() {
        List<String> selected=new ArrayList<>();
        for (int i=0;i<mods.length;i++) {
            File file=mods[i];
            if (file!=null) selected.add(LOADERS[i]);
            paths[i].setText(file==null ? "" : file.getName());
            paths[i].setToolTipText(file==null ? null : file.getAbsolutePath());
            buttons[i].setText(file==null ? "Browse…" : "Remove");
        }
        summary.setText("("+(selected.isEmpty() ? "optional" : String.join(", ",selected))+")");
    }

    private void select() {
        JFileChooser picker=chooser("Select ModLoader, ModLoaderMP or Forge",true);
        picker.setMultiSelectionEnabled(true);
        if (picker.showOpenDialog(frame)!=JFileChooser.APPROVE_OPTION) return;
        File[] files=picker.getSelectedFiles();
        if (files.length==0 && picker.getSelectedFile()!=null) files=new File[]{picker.getSelectedFile()};
        try {
            File[] found=Installer.identifyMods(files);
            for (int i=0;i<found.length;i++) {
                if (found[i]!=null && mods[i]!=null && !mods[i].equals(found[i]))
                    throw new IOException("Remove the current "+LOADERS[i]+" file before replacing it.");
            }
            for (int i=0;i<found.length;i++) if (found[i]!=null) mods[i]=found[i];
            directory=picker.getCurrentDirectory();
            refresh();
        } catch (IOException | SecurityException e) {
            error(e.getMessage());
        }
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
        List<File> inputs=new ArrayList<>();
        inputs.add(base);
        for (File mod:mods) if (mod!=null) inputs.add(mod);
        try {
            String action=Installer.create(inputs.toArray(new File[0]),out.toPath());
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
