import com.google.gson.*;
import com.mongodb.client.*;
import com.mongodb.MongoException;
import org.bson.Document;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static java.nio.file.StandardOpenOption.*;

public final class Launcher {
    static final String LOCAL = "127.0.0.1", MONGO = "mongodb://127.0.0.1:27373";
    static final Path LOGS = Path.of("logs");
    static final Color NAVY = new Color(0x13233e), INK = new Color(0x182e4b), GREEN = new Color(0x007961);
    static volatile boolean closing, finished;
    static boolean headless;
    static JFrame frame;
    static JLabel state, hint, address, updateInfo;
    static JButton stop, updateButton;
    static int http, game;
    static Process server, database;
    static MongoClient client;

    static JLabel label(String s, int size, int weight, Color color) {
        var l = new JLabel(s);
        l.setForeground(color);
        l.setFont(new Font("Segoe UI", weight, size));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    static void window() {
        frame = new JFrame("AstaPS Server 7.3");
        frame.setIconImage(new ImageIcon(Launcher.class.getResource("/logo.png")).getImage());
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) { requestStop(); }
        });
        var top = new JPanel(new BorderLayout());
        top.setBackground(NAVY);
        top.setBorder(new EmptyBorder(18,24,18,24));
        top.add(label("AstaPS",24,Font.BOLD,Color.WHITE), BorderLayout.WEST);
        top.add(label("LOCAL SERVER    /    7.3",12,Font.BOLD,new Color(0x67e3cb)),BorderLayout.EAST);
        frame.add(top, BorderLayout.NORTH);
        var body = new JPanel();
        body.setBackground(Color.WHITE);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(new EmptyBorder(20,24,20,24));
        state = label("Starting up",22,Font.BOLD,INK);
        hint = label("Checking local files and ports...",14,Font.PLAIN,INK);
        address = label(" ",17,Font.BOLD,INK);
        body.add(state);
        body.add(Box.createVerticalStrut(6));
        body.add(hint);
        body.add(Box.createVerticalStrut(20));
        body.add(address);
        body.add(Box.createVerticalStrut(5));
        body.add(label("First login: type username&&password in the username box.",14,Font.PLAIN,INK));
        body.add(label("Use a new local password. The username box shows what you type.",13,Font.PLAIN,INK));
        body.add(Box.createVerticalStrut(24));
        var buttons = new JPanel(new FlowLayout(FlowLayout.LEFT,0,0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        stop = new JButton("Stop and exit");
        stop.addActionListener(e -> requestStop());
        buttons.add(stop);
        for (String item : new String[]{"Getting started.txt","logs"}) {
            var b = new JButton(item.equals("logs") ? "Open logs" : "How to play");
            b.addActionListener(e -> {
                try { Desktop.getDesktop().open(new File(item)); }
                catch (IOException ex) { JOptionPane.showMessageDialog(frame,ex.getMessage()); }
            });
            buttons.add(Box.createHorizontalStrut(10));
            buttons.add(b);
        }
        var quickLock = new JButton("Quick Lock...");
        quickLock.addActionListener(e -> quickLockOptions(quickLock));
        buttons.add(Box.createHorizontalStrut(10));
        buttons.add(quickLock);
        body.add(buttons);
        body.add(Box.createVerticalStrut(16));
        updateInfo = label("Updates will be checked when the server is online.",13,Font.PLAIN,INK);
        body.add(updateInfo);
        body.add(Box.createVerticalStrut(6));
        updateButton = new JButton("Check for updates");
        updateButton.setEnabled(false);
        updateButton.addActionListener(e -> {
            updateButton.setEnabled(false);
            Updates.worker.execute(() -> Updates.check(true));
        });
        body.add(updateButton);
        frame.add(body);
        frame.pack();
        frame.setSize(Math.max(525,frame.getWidth()),frame.getHeight()+20);
        frame.setResizable(false);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    static void quickLockOptions(JButton button) {
        boolean managed = Files.isRegularFile(Path.of("quick-lock-state.toml"));
        String message = managed
            ? "AstaPS manages Quick Lock on this PC.\nClose the game before removing the fix."
            : "Close the game, then choose the folder containing GenshinImpact.exe.\n"
                + "Requires the supported 7.3 client with an existing plugin list.\n"
                + "AstaPS will back up config.toml before adding Quick Lock.";
        String[] actions = { managed ? "Remove Quick Lock" : "Choose game folder", "Cancel" };
        if (JOptionPane.showOptionDialog(frame,message,"Quick Lock 7.3",JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.INFORMATION_MESSAGE,null,actions,actions[1])!=0) return;
        Path helper = Path.of("quick-lock-setup.exe").toAbsolutePath();
        ProcessBuilder command = new ProcessBuilder(helper.toString(),"remove");
        if (!managed) {
            var chooser = new JFileChooser();
            chooser.setDialogTitle("Select the folder containing GenshinImpact.exe");
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            chooser.setAcceptAllFileFilterUsed(false);
            if (chooser.showDialog(frame,"Enable Quick Lock")!=JFileChooser.APPROVE_OPTION) return;
            command.command(helper.toString(),"install",chooser.getSelectedFile().getAbsolutePath());
        }
        button.setEnabled(false);
        Thread.startVirtualThread(() -> {
            int code;
            try { code=command.start().waitFor(); }
            catch (Exception ex) { code=6; }
            String result=switch(code) {
                case 0 -> managed ? "Removed the Quick Lock changes made by AstaPS."
                        : "Quick Lock registered. Restart the game and check QuickLock73.log.";
                case 1 -> "Quick Lock is already registered. Your existing copy was kept.";
                case 2 -> "The game or its existing plugin list was not found. No changes made.";
                case 3 -> "This version of GenshinImpact.exe is unsupported. No changes made.";
                case 4 -> "A different Quick Lock DLL was found. Your copy was kept.";
                case 5 -> "Quick Lock is already managed by this installation.";
                default -> "Quick Lock setup could not finish. Close the game and check folder permissions.";
            };
            int messageType=code==0 || code==1 ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.WARNING_MESSAGE;
            SwingUtilities.invokeLater(() -> {
                button.setEnabled(true);
                if (!closing) JOptionPane.showMessageDialog(frame,result,"Quick Lock 7.3",messageType);
            });
        });
    }

    static void requestStop() {
        if (finished) { frame.dispose(); System.exit(0); }
        closing = true;
        updateButton.setEnabled(false);
        stop.setEnabled(false);
        status("Stopping", "Waiting for the server to save and close.");
    }

    static void status(String title, String message) {
        System.out.println(title + " - " + message);
        if (!headless) SwingUtilities.invokeLater(() -> {
            state.setText(title);
            state.setForeground(title.equals("Online") ? GREEN : INK);
            hint.setText(message);
            if (http > 0) address.setText("http://" + LOCAL + ":" + http);
            if (finished) { stop.setText("Close"); stop.setEnabled(true); }
        });
    }

    static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }

    static int port(JsonObject s, String role) throws IOException {
        var c = s.getAsJsonObject(role);
        require(LOCAL.equals(c.get("bindAddress").getAsString()) &&
                LOCAL.equals(c.get("accessAddress").getAsString()),"Use 127.0.0.1 for both server addresses.");
        int p = c.get("bindPort").getAsInt();
        require(p > 0 && p <= 65535,"Invalid port in config.json.");
        return p;
    }

    static void checkTcp(int p) throws IOException {
        try (var socket = new ServerSocket()) {
            socket.setReuseAddress(false);
            socket.bind(new InetSocketAddress(LOCAL, p));
        } catch (IOException ex) {
            throw new IOException("TCP port " + p + " is busy. Close the other server and try again.",ex);
        }
    }

    static void check() throws Exception {
        var c = JsonParser.parseString(Files.readString(Path.of("config.json"))).getAsJsonObject();
        for (String part : new String[]{"game","server"}) {
            var d = c.getAsJsonObject("databaseInfo").getAsJsonObject(part);
            require(MONGO.equals(d.get("connectionUri").getAsString()),"Restore the local database address in config.json.");
        }
        var s = c.getAsJsonObject("server");
        http = port(s,"http");
        game = port(s,"game");
        require(http != 27373 && s.getAsJsonObject("game").get("enableConsole").getAsBoolean(),
                "Restore the server ports and console in config.json.");
        for (String dir : new String[]{"BinOutput","ExcelBinOutput","Server","TextMap","Scripts","ScriptSceneData"})
            require(Files.isDirectory(Path.of("resources",dir)),"Missing resources. Run setup again.");
        checkTcp(http);
        checkTcp(27373);
        try (var socket = new DatagramSocket(null)) {
            socket.setReuseAddress(false);
            socket.bind(new InetSocketAddress(LOCAL,game));
        } catch (IOException ex) {
            throw new IOException("UDP port " + game + " is busy. Close the other server and try again.",ex);
        }
    }

    static Process start(String log, String... command) throws IOException {
        return new ProcessBuilder(command).redirectErrorStream(true)
            .redirectOutput(LOGS.resolve(log).toFile()).start();
    }

    static boolean ownsDatabase() {
        if (database == null || !database.isAlive() || client == null) return false;
        try {
            var info = client.getDatabase("admin").runCommand(new Document("serverStatus",1));
            return ((Number)info.get("pid")).longValue() == database.pid() && database.isAlive();
        } catch (MongoException ex) { return false; }
    }

    static void startDatabase() throws Exception {
        status("Starting database","Preparing your local saves.");
        Files.createDirectories(Path.of("saves"));
        database = start("mongo-console.log","mongo\\mongod.exe","--dbpath","saves","--bind_ip",LOCAL,
                "--port","27373","--wiredTigerCacheSizeGB","0.5","--logpath","logs\\mongo.log","--logappend");
        client = MongoClients.create(MONGO+"/?directConnection=true&serverSelectionTimeoutMS=1200&connectTimeoutMS=1000&socketTimeoutMS=4000");
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        while (!ownsDatabase()) {
            require(database.isAlive(),"Database startup failed. See mongo-console.log and mongo.log.");
            require(System.nanoTime() < end,"Database startup timed out. See mongo.log.");
            Thread.sleep(300);
        }
    }

    static void stopDatabase() throws Exception {
        if (database == null || !database.isAlive()) return;
        status("Closing database","Finishing disk writes. Please wait.");
        if (ownsDatabase()) {
            try { client.getDatabase("admin").runCommand(new Document("shutdown",1).append("timeoutSecs",1)); }
            catch (MongoException expectedDisconnect) { /* mongod closes its socket during shutdown */ }
        }
        if (!database.waitFor(30,TimeUnit.SECONDS)) {
            // Only the child started by this launcher can be terminated here.
            database.destroy();
            database.waitFor();
            throw new IOException("Database did not close normally. See mongo.log.");
        }
    }

    static int players() {
        try {
            var url = URI.create("http://"+LOCAL+":"+http+"/api/status").toURL();
            var con = (HttpURLConnection)url.openConnection(Proxy.NO_PROXY);
            con.setConnectTimeout(800);
            con.setReadTimeout(2000);
            con.setInstanceFollowRedirects(false);
            try (var reader = new InputStreamReader(con.getInputStream())) {
                var g = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("game");
                if (g.getAsJsonObject("tick").get("completedCount").getAsLong() > 0)
                    return g.get("players").getAsInt();
            } finally { con.disconnect(); }
        } catch (IOException | RuntimeException ignored) { }
        return -1;
    }

    static void runServer() throws Exception {
        check();
        if (closing) return;
        Updates.prepare();
        startDatabase();
        if (closing) return;
        status("Loading game data","First launch can take a few minutes.");
        server = start("server-console.log","runtime\\bin\\java.exe","-Xmx6g","-Dastaps.legacy72Packets=true",
                "-Dfile.encoding=UTF-8","-jar",Updates.running.jar().toString());
        int previous = -1;
        boolean ready = false;
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
        while (server.isAlive() && !closing) {
            require(database.isAlive(),"Database stopped. See mongo.log.");
            int n = players();
            if (!ready && n >= 0) {
                Updates.healthy();
                ready = true;
            }
            require(!Updates.testing || System.nanoTime() < deadline,"Update timed out. Reopen to restore the previous build.");
            if (n != previous) {
                if (n >= 0) status("Online", "Ready for your 7.3 client.    Players online: " + n);
                else status("Checking server","Waiting for the server to respond.");
                previous = n;
            }
            server.waitFor(n < 0 ? 1 : 3,TimeUnit.SECONDS);
        }
        require(closing,"Server exited. See server-console.log for details.");
    }

    static void shutdown() throws Exception {
        try {
            if (server != null && server.isAlive()) {
                status("Saving progress","Waiting for the game server to close.");
                try {
                    var input = server.getOutputStream();
                    input.write("stop\r\n".getBytes());
                    input.flush();
                } catch (IOException ignored) { }
                if (!server.waitFor(150,TimeUnit.SECONDS)) {
                    server.destroy();
                    server.waitFor();
                    throw new IOException("Server stop timed out. Check server-console.log.");
                }
            }
        } finally {
            try { stopDatabase(); } finally { if (client != null) client.close(); }
        }
    }

    public static void main(String[] args) throws Exception {
        headless = args.length == 1 && args[0].equals("--console");
        System.setProperty("logback.configurationFile","launcher-logging.xml");
        if (headless) Thread.startVirtualThread(() -> {
            try { System.in.read(); } catch (IOException ignored) { }
            closing = true;
        });
        else {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            SwingUtilities.invokeAndWait(Launcher::window);
        }
        Files.createDirectories(LOGS);
        try (var lock = FileChannel.open(Path.of("running.lock"),CREATE,WRITE,
                    com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE)) {
            require(lock.tryLock() != null,"AstaPS Server is already open.");
            System.setErr(new PrintStream(LOGS.resolve("launcher.log").toFile()));
            try { runServer(); } finally {
                shutdown();
                if (Updates.testing) Updates.rollback();
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            finished = true;
            status("Could not run AstaPS", ex instanceof IOException && ex.getMessage()!=null && ex.getMessage().length()<68
                ? ex.getMessage() : "Check config.json and logs/launcher.log for details.");
            if (headless) System.exit(1);
            return;
        }
        status("Stopped","Your local server has closed.");
        System.exit(0);
    }
}
