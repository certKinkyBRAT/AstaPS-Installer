import javax.swing.*;
import java.awt.*;
import java.nio.file.*;
import java.util.concurrent.*;

/** Integration test against GitHub. Runs solely in an empty throwaway working folder. */
public class PromptTest {
    static volatile String action;
    static volatile int dialogs;
    static boolean click(Container c,String label) {
        for (Component comp:c.getComponents()) {
            if (comp instanceof JButton b && label.equals(b.getText())) {
                b.doClick();
                return true;
            }
            if (comp instanceof Container child && click(child,label)) return true;
        }
        return false;
    }
    static void assertThat(boolean condition,String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    static void runCheck(String choice,boolean manual) throws Exception {
        action=choice;
        var f=Updates.worker.submit(()->Updates.check(manual));
        f.get(60,TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(()->{});
    }
    public static void main(String[] args) throws Exception {
        if (!Path.of("").toAbsolutePath().getFileName().toString().startsWith("PromptTest-") || Files.exists(Updates.ROOT))
            throw new Exception("Run only in a new PromptTest- directory");
        int code=1;
        try {
            SwingUtilities.invokeAndWait(()->{
                Launcher.window();
                Launcher.frame.setLocation(-10000,-10000);
                new Timer(150,e->{
                    for(var window:Window.getWindows())
                        if(window instanceof JDialog d && d.isShowing() && d.getTitle().equals("AstaPS update")
                                && click(d,action)) dialogs++;
                }).start();
            });
            Updates.prepare();
            Updates.running=new Updates.Release(74,"",0,"");
            runCheck("Later",false);
            assertThat(dialogs==1 && !Files.exists(Updates.PENDING),"Later should leave no staged update");
            runCheck("Later",false);
            assertThat(dialogs==1,"Dismissal should persist for this session");
            runCheck("Later",true);
            assertThat(dialogs==2,"Manual check should redisplay the offer");
            System.out.println("PASS: release prompt, Later, scheduled suppression, manual recheck");
            Updates.running=Updates.ORIGINAL;
            Updates.dismissed=""; // New session on the pre-merge resource revision.
            Updates.put(Updates.REVISION,"cdf2bac831958a5a119bbcdde3210dcf5ffa5d89");
            runCheck("Download for next start",false);
            assertThat(dialogs==3 && Files.exists(Updates.PENDING) && !Files.exists(Updates.RES),"Consent and staging");
            System.out.println("PASS: accepted resource prompt, no live changes");
            Updates.prepare();
            assertThat(Updates.testing && Files.exists(Updates.RES.resolve("Scripts/Scene/20412/scene20412.lua")),"Launch staging");
            Updates.healthy();
            Updates.worker.submit(()->{}).get(30,TimeUnit.SECONDS);
            SwingUtilities.invokeAndWait(()->{});
            assertThat(Launcher.updateInfo.getText().contains("Up to date"),"Check after update");
            System.out.println("PASS: after startup no repeat prompt");
            code=0;
        } finally {
            System.out.println("Exit "+code);
            if (code==0) System.exit(0);
            else if (Launcher.frame!=null) {
                SwingUtilities.invokeLater(()->Launcher.frame.dispose());
                Thread.ofPlatform().start(()-> {
                    try { Thread.sleep(1000); } catch(InterruptedException ignored) {}
                    System.exit(1);
                });
            }
        }
    }
}
