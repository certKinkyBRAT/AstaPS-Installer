import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import javax.swing.*;
import static java.nio.file.StandardCopyOption.*;

/** Downloads are opt-in. Only a stopped server may activate staged files. */
final class Updates {
    static final int BASE = 75;
    static final String BASE_RES = "79362591077e7dccac8c31ed37ecdd56a60cc1bd";
    static final String OWNER = "certKinkyBRAT/AstaPS-";
    static final String API = "https://api.github.com/repos/" + OWNER;
    static final String ASSETS = "https://github.com/" + OWNER + "Starforge/releases/download/";
    static final Path ROOT = Path.of("updates"), RES = Path.of("resources");
    static final Path ACTIVE = ROOT.resolve("active.json"), PENDING = ROOT.resolve("pending.json"),
            TRIAL = ROOT.resolve("starting.json"), REVISION = Path.of("resource-revision.txt");
    static final Gson JSON = new Gson();
    static final String BUNDLED = "grasscutter-7.3.0.jar";
    static final Pattern FILE = Pattern.compile("(BinOutput|ExcelBinOutput|Scripts|ScriptSceneData|Server|TextMap)/[a-zA-Z0-9 _./()-]+\\.(json|lua)");
    static final long MB = 1024L * 1024;
    record Release(int build, String sha, long size, String commit) {
        Path jar() { return build == BASE ? Path.of(BUNDLED) : ROOT.resolve("server-" + build + ".jar"); }
        String tag() { return "7.3-build." + build; }
    }
    static final Release ORIGINAL = new Release(BASE,"",0,"");
    record Change(String name, String hash, boolean existed) {}
    record Plan(Release server, String from, String to, List<Change> files, String id) {
        Path folder() { return ROOT.resolve(UUID.fromString(id).toString()); }
    }
    static volatile Release running = ORIGINAL;
    static volatile boolean testing;
    static String dismissed = "";
    static final ScheduledExecutorService worker =
        Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("AstaPS updates").factory());

    static void ensure(boolean condition,String message) throws IOException {
        if (!condition) throw new IOException(message);
    }

    static void put(Path dest, String value) throws IOException {
        Files.createDirectories(dest.getParent() == null ? Path.of(".") : dest.getParent());
        var tmp = dest.resolveSibling(dest.getFileName()+".new");
        Files.writeString(tmp,value);
        Files.move(tmp,dest,ATOMIC_MOVE,REPLACE_EXISTING);
    }

    static String revision() throws IOException {
        String sha = Files.exists(REVISION) ? Files.readString(REVISION).strip() : BASE_RES;
        ensure(sha.matches("[a-f0-9]{40}"),"Bad resource revision");
        return sha;
    }

    static String digest(Path file, boolean git) throws Exception {
        var hash = MessageDigest.getInstance(git ? "SHA-1" : "SHA-256");
        if (git) hash.update(("blob " + Files.size(file) + "\0").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        try (var in = new DigestInputStream(Files.newInputStream(file),hash)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(hash.digest());
    }

    static void verify(Release rel,Path file) throws Exception {
        ensure(rel.build > BASE && rel.sha.matches("[0-9a-f]{64}") && rel.commit.matches("[0-9a-f]{40}")
                && Files.size(file) == rel.size && digest(file,false).equals(rel.sha),"Invalid server download");
        try (var jar = new JarFile(file.toFile())) {
            ensure("emu.grasscutter.Grasscutter".equals(jar.getManifest().getMainAttributes().getValue("Main-Class"))
                    && jar.getEntry("emu/grasscutter/Grasscutter.class") != null,"Unexpected JAR");
            var props = new Properties();
            try (var in = jar.getInputStream(jar.getJarEntry("META-INF/astaps-build.properties"))) { props.load(in); }
            var ref = props.getProperty("gitHash","");
            ensure(ref.matches("[a-f0-9]{7,40}") && rel.commit.startsWith(ref),"Build commit mismatch");
        }
    }

    static void fetch(String url, OutputStream out, long limit) throws IOException {
        var uri = URI.create(url);
        for (int attempt = 0; attempt < 4; attempt++) {
            ensure("https".equals(uri.getScheme()) && uri.getPort()==-1 && uri.getUserInfo()==null &&
                    Set.of("github.com","api.github.com","raw.githubusercontent.com","release-assets.githubusercontent.com",
                            "objects.githubusercontent.com").contains(uri.getHost()),"Unexpected host");
            var con = (HttpURLConnection)uri.toURL().openConnection();
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(6000);
            con.setReadTimeout(20000);
            con.setRequestProperty("User-Agent","AstaPS-Server-7.3");
            try {
                int code = con.getResponseCode();
                if (code==301 || code==302 || code==307 || code==308) {
                    uri = uri.resolve(con.getHeaderField("Location"));
                    continue;
                }
                ensure(code==200,"GitHub HTTP "+code);
                ensure(con.getContentLengthLong() <= limit,"Download too large");
                try (var in = con.getInputStream()) {
                    var buffer = new byte[65536];
                    int n;
                    while ((n=in.read(buffer))!=-1) {
                        ensure((limit-=n)>=0 && !Launcher.closing,"Download stopped");
                        out.write(buffer,0,n);
                    }
                }
                return;
            } finally { con.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }

    static JsonObject metadata(String path) throws IOException {
        var data = new ByteArrayOutputStream();
        fetch(API+path,data,10*MB);
        return JsonParser.parseString(data.toString(java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
    }

    static Release release(JsonObject info, Release current) throws IOException {
        String tag=info.get("tag_name").getAsString();
        if (!tag.matches("7\\.3-build\\.[1-9][0-9]{0,8}") || info.get("draft").getAsBoolean()
                || info.get("prerelease").getAsBoolean()) return current;
        int build=Integer.parseInt(tag.substring(tag.lastIndexOf('.')+1));
        if (build<=current.build) return current;
        for (var asset : info.getAsJsonArray("assets")) {
            var a=asset.getAsJsonObject();
            if (!a.get("name").getAsString().equals("grasscutter.jar") || !"uploaded".equals(a.get("state").getAsString())) continue;
            String sha=a.get("digest").getAsString(), commit=info.get("target_commitish").getAsString();
            long size=a.get("size").getAsLong();
            ensure(sha.matches("sha256:[0-9a-f]{64}") && commit.matches("[0-9a-f]{40}") && size>0 && size<=500*MB,"Incomplete release");
            return new Release(build,sha.substring(7),size,commit);
        }
        throw new IOException("Release upload incomplete");
    }

    static Path resource(String name) throws IOException {
        ensure(FILE.matcher(name).matches(),"Unexpected resource path");
        Path target=RES;
        for (String part : name.split("/")) {
            ensure(!part.isBlank() && !part.endsWith(".") && !part.endsWith(" ") &&
                !part.matches("(?i)(con|nul|prn|aux|com[0-9]|lpt[0-9])(\\..*)?"),"Invalid path");
            target=target.resolve(part);
            ensure(!Files.isSymbolicLink(target),"Linked resource");
        }
        return target;
    }

    static List<Change> changes(String from,String to) throws Exception {
        ensure(from.matches("[a-f0-9]{40}") && to.matches("[a-f0-9]{40}"),"Invalid revision");
        if (from.equals(to)) return List.of();
        var diff=metadata("Resource/compare/"+from+"..."+to);
        var files=diff.getAsJsonArray("files");
        ensure(from.equals(diff.getAsJsonObject("merge_base_commit").get("sha").getAsString())
                && files.size()<300,"Resource history needs a full refresh");
        var result=new ArrayList<Change>();
        var seen=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (var value : files) {
            var f=value.getAsJsonObject();
            var name=f.get("filename").getAsString();
            var status=f.get("status").getAsString();
            if ("renamed".equals(status) && FILE.matcher(f.get("previous_filename").getAsString()).matches())
                throw new IOException("Resource rename needs a full refresh");
            if (!name.matches("(BinOutput|ExcelBinOutput|Scripts|ScriptSceneData|Server|TextMap)/.*\\.(json|lua)")) continue;
            Path target=resource(name);
            ensure(seen.add(name) && Set.of("added","modified","removed").contains(status),"Unsupported resource change");
            var sha=status.equals("removed") ? "" : f.get("sha").getAsString();
            ensure(sha.isEmpty() || sha.matches("[a-f0-9]{40}"),"Bad blob ID");
            result.add(new Change(name,sha,Files.exists(target)));
        }
        return result;
    }

    static void stage(Plan plan) throws Exception {
        Path folder=Files.createDirectories(plan.folder());
        var next=plan.server;
        if (next.build>running.build) {
            note("Downloading "+next.tag()+" ...");
            Path part=folder.resolve("download.part");
            try (var out=Files.newOutputStream(part)) { fetch(ASSETS+next.tag()+"/grasscutter.jar",out,next.size); }
            verify(next,part);
            Files.move(part,next.jar(),ATOMIC_MOVE,REPLACE_EXISTING);
        }
        long remaining=1024*MB;
        int i=0;
        for (var f : plan.files) {
            resource(f.name);
            note("Preparing resource "+(++i)+" of "+plan.files.size());
            if (f.hash.isEmpty()) continue;
            var path=folder.resolve("new").resolve(f.name);
            Files.createDirectories(path.getParent());
            var url="https://raw.githubusercontent.com/"+OWNER+"Resource/"+plan.to+"/"+f.name.replace(" ","%20");
            try (var out=Files.newOutputStream(path)) { fetch(url,out,remaining); }
            remaining-=Files.size(path);
            ensure(digest(path,true).equals(f.hash),"Resource hash mismatch");
        }
        ensure(!Launcher.closing,"Closing");
        put(PENDING,JSON.toJson(plan));
    }

    static void copy(Path source,Path dest) throws IOException {
        Files.createDirectories(dest.getParent());
        var tmp=Files.createTempFile(dest.getParent(),"astaps-", ".tmp");
        try {
            Files.copy(source,tmp,REPLACE_EXISTING);
            Files.move(tmp,dest,ATOMIC_MOVE,REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }

    static Plan read(Path path) throws IOException {
        return JSON.fromJson(Files.readString(path),Plan.class);
    }

    // A trial becomes permanent only after the new game server has completed a tick.
    static void rollback() throws Exception {
        if (!Files.exists(TRIAL)) return;
        var plan=read(TRIAL);
        for (var f : plan.files) {
            Path dest=resource(f.name);
            if (f.existed) copy(plan.folder().resolve("backup").resolve(f.name),dest);
            else if (Files.exists(dest) && f.hash.equals(digest(dest,true))) Files.delete(dest);
        }
        put(REVISION,plan.from);
        if (Files.exists(plan.folder().resolve("old.json"))) copy(plan.folder().resolve("old.json"),ACTIVE);
        else Files.deleteIfExists(ACTIVE);
        Files.move(TRIAL,plan.folder().resolve("failed.json"),REPLACE_EXISTING);
        testing=false;
    }

    static Release installed() throws Exception {
        if (!Files.exists(ACTIVE)) return ORIGINAL;
        Release active=JSON.fromJson(Files.readString(ACTIVE),Release.class);
        if (active.build==BASE) return ORIGINAL;
        verify(active,active.jar());
        return active;
    }

    static void prepare() throws Exception {
        Files.createDirectories(ROOT);
        if (Files.exists(TRIAL)) {
            rollback();
            note("Previous update failed. Restored the last working build.");
        }
        running=installed();
        if (!Files.exists(PENDING)) return;
        try {
            var plan=read(PENDING);
            ensure(plan.from.equals(revision()) && plan.to.matches("[0-9a-f]{40}") &&
                    plan.server.build>=running.build,"Stale update");
            if (plan.server.build>BASE) verify(plan.server,plan.server.jar());
            else ensure(plan.server.equals(ORIGINAL),"Invalid base build");
            if (Files.exists(ACTIVE)) copy(ACTIVE,plan.folder().resolve("old.json"));
            for (var f : plan.files) {
                var path=resource(f.name);
                ensure(Files.exists(path)==f.existed,"Resource changed while staged");
                if (!f.hash.isEmpty()) ensure(f.hash.equals(digest(plan.folder().resolve("new").resolve(f.name),true)),"Resource changed");
                if (f.existed) copy(path,plan.folder().resolve("backup").resolve(f.name));
            }
            Files.move(PENDING,TRIAL,ATOMIC_MOVE);
            for (var f : plan.files) {
                var path=resource(f.name);
                if (f.hash.isEmpty()) Files.deleteIfExists(path);
                else copy(plan.folder().resolve("new").resolve(f.name),path);
            }
            testing=true;
            running=plan.server;
            note("Trying the update. Waiting for a healthy server.");
        } catch (Exception ex) {
            ex.printStackTrace();
            rollback();
            Files.deleteIfExists(PENDING);
            note("Update rejected. Using the previous build.");
        }
    }

    static void healthy() throws Exception {
        if (testing) {
            var plan=read(TRIAL);
            put(ACTIVE,JSON.toJson(running));
            put(REVISION,plan.to);
            Files.move(TRIAL,plan.folder().resolve("applied.json"),ATOMIC_MOVE);
            testing=false;
        }
        if (!Launcher.headless) {
            SwingUtilities.invokeLater(() -> Launcher.updateButton.setEnabled(true));
            worker.scheduleWithFixedDelay(()->check(false),0,30,TimeUnit.MINUTES);
        }
    }

    static void note(String message) {
        System.out.println(message);
        if (!Launcher.headless) SwingUtilities.invokeLater(()-> Launcher.updateInfo.setText(message));
    }

    static boolean prompt(String text) throws Exception {
        var result=new FutureTask<Boolean>(() -> JOptionPane.showOptionDialog(Launcher.frame,text,
                "AstaPS update",JOptionPane.YES_NO_OPTION,JOptionPane.QUESTION_MESSAGE,null,
                new String[]{"Download for next start","Later"},"Later")==0);
        SwingUtilities.invokeLater(result);
        return result.get();
    }

    static void check(boolean manual) {
        if (Launcher.closing || Launcher.finished) return;
        SwingUtilities.invokeLater(()->Launcher.updateButton.setEnabled(false));
        try {
            if (Files.exists(PENDING)) {
                note("Update ready. Stop and reopen AstaPS to apply it.");
                return;
            }
            note("Checking GitHub for updates...");
            var next=running;
            boolean unavailable=false;
            try { next=release(metadata("Starforge/releases/latest"),running); }
            catch(Exception ex) { ex.printStackTrace(); unavailable=true; }
            String from=revision(), to=from;
            try {
                String head=metadata("Resource/commits/main").get("sha").getAsString();
                ensure(head.matches("[a-f0-9]{40}"),"Bad GitHub revision");
                to=head;
            } catch(Exception ex) { ex.printStackTrace(); unavailable=true; }
            boolean refresh=false;
            List<Change> files=List.of();
            if (!from.equals(to)) {
                try { files=changes(from,to); }
                catch (Exception ex) {
                    ex.printStackTrace();
                    refresh=true;
                    to=from;
                }
            }
            var key=next.build+"-"+to+"-"+refresh;
            var summary=running.build==BASE ? "Bundled server" : "Build "+running.build;
            if (next.equals(running) && to.equals(from) && !refresh) {
                note(unavailable ? "GitHub check incomplete. Retrying in 30 minutes." : summary+"  |  Up to date");
                return;
            }
            note(refresh ? "Resource update needs a full refresh. Check for details." : "Update available for the next start.");
            if ((!manual && dismissed.equals(key)) || Launcher.closing) return;
            if (refresh) {
                SwingUtilities.invokeAndWait(()->JOptionPane.showMessageDialog(Launcher.frame,
                    "A new resource revision could not be applied automatically.\nCheck AstaPS-Resource on GitHub or retry later."));
                if (next.equals(running)) { dismissed=key; return; }
            }
            String text="AstaPS 7.3 update available\n\n";
            if (!next.equals(running)) text+="Server build "+next.build+" ("+(next.size/MB)+" MiB)\n"
                    +"The release may omit local patches from the bundled server.\n";
            if (!to.equals(from)) text+="Resources "+to.substring(0,8)+" ("+files.size()+" files)\n"
                    +"Changed files are backed up before replacement.\n";
            text+="\nApplies next start. Your current game will continue.\nBack up saves before switching builds.";
            if (unavailable) text+="\nOne update source is unavailable. Only listed changes will apply.";
            if (Launcher.closing || Launcher.finished || !prompt(text)) { dismissed=key; return; }
            stage(new Plan(next,from,to,files,UUID.randomUUID().toString()));
            note("Update ready. Stop and reopen AstaPS to apply it.");
        } catch (Exception ex) {
            ex.printStackTrace();
            note("Update check or download failed. You can keep playing.");
        } finally {
            SwingUtilities.invokeLater(()->Launcher.updateButton.setEnabled(!Launcher.closing));
        }
    }
}
