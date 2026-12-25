import java.nio.file.*;
import java.awt.*;
import javax.swing.*;
import java.util.concurrent.atomic.AtomicInteger;
/** Exercise the launcher's plugin dialog in an isolated sample directory. */
public class QuickWindowTest {
    static JButton button(Container parent,String label) {
        for (Component c:parent.getComponents()) {
            if(c instanceof JButton b && label.equals(b.getText()))return b;
            if(c instanceof Container nested){JButton b=button(nested,label);if(b!=null)return b;}
        }
        return null;
    }
    static JFileChooser picker(Container parent) {
        for (Component c:parent.getComponents()){
            if(c instanceof JFileChooser f)return f;
            if(c instanceof Container nested){var f=picker(nested);if(f!=null)return f;}
        }
        return null;
    }
    public static void main(String[] args)throws Exception {
        var dir=Path.of("Sample Game").toAbsolutePath();
        var dll=dir.resolve("AstaQuickLock73.dll");
        var cfg=dir.resolve("config.toml");
        var state=Path.of("quick-lock-state.toml");
        if (!dir.getParent().getFileName().toString().startsWith("QuickLockTest-") || Files.exists(dll) || Files.exists(state))throw new Exception("Test only");
        var before=Files.readString(cfg);
        SwingUtilities.invokeAndWait(()->{
            Launcher.window();
            Launcher.frame.setLocation(-9000,-9000);
            var b=button(Launcher.frame,"Quick Lock...");
            if (b==null) throw new AssertionError();
            var clicks=new AtomicInteger();
            new Timer(250,e->{
                try {
                    for(var w:Window.getWindows()) if(w instanceof JDialog d && d.isShowing()) {
                        var f=picker(d);
                        if (f!=null) {
                            f.setSelectedFile(dir.toFile());f.approveSelection();return;
                        }
                        if (!"Quick Lock 7.3".equals(d.getTitle()))continue;
                        for(var title:new String[]{"Choose game folder","Remove Quick Lock","OK"}) {
                            var action=button(d,title);
                            if (action==null) continue;
                            System.out.println(title);
                            action.doClick();
                            if (title.equals("OK")) {
                                if (clicks.incrementAndGet()==1) {
                                    if(!Files.exists(dll) || !Files.exists(state) || !Files.readString(cfg).contains("AstaQuickLock73.dll"))
                                        throw new Exception("Not installed");
                                    SwingUtilities.invokeLater(b::doClick);
                                } else {
                                    if(Files.exists(dll) || Files.exists(state) || !Files.readString(cfg).equals(before))
                                        throw new Exception("Not clean");
                                    System.out.println("PASS - launcher can register and remove with exact settings restoration");
                                    System.exit(0);
                                }
                            }
                            return;
                        }
                    }
                }catch(Exception x){x.printStackTrace();System.exit(1);}
            }).start();
            SwingUtilities.invokeLater(b::doClick);
        });
        Thread.sleep(30000);
        System.exit(2);
    }
}
