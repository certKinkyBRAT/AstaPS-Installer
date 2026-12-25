import java.nio.file.*;
import java.util.*;
import java.io.*;
import com.google.gson.*;
import static java.nio.file.StandardCopyOption.*;

class UpdateTest {
    static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        if (!Path.of("").toAbsolutePath().getFileName().toString().startsWith("UpdateTest-"))
            throw new Exception("Run only in a new UpdateTest- directory");
        Launcher.headless=true;
        var real=Updates.metadata("Starforge/releases/tags/7.3-build.75");
        var latest=Updates.metadata("Starforge/releases/latest");
        var head=Updates.metadata("Resource/commits/main").get("sha").getAsString();
        System.out.println("GitHub public latest "+latest.get("tag_name")+" resources "+head);
        var old=new Updates.Release(74,"",0,"");
        var rel=Updates.release(real,old);
        check(rel.build()==75);
        check(Updates.release(real,Updates.ORIGINAL)==Updates.ORIGINAL);
        var simulated=real.deepCopy();
        simulated.addProperty("tag_name","7.3-build.76");
        var next=Updates.release(simulated,Updates.ORIGINAL);
        check(next.build()==76);
        simulated.addProperty("prerelease",true);
        check(Updates.release(simulated,Updates.ORIGINAL)==Updates.ORIGINAL);
        simulated.addProperty("prerelease",false);
        simulated.addProperty("tag_name","7.4-build.78");
        check(Updates.release(simulated,Updates.ORIGINAL)==Updates.ORIGINAL);
        System.out.println("Version and channel checks passed");
        for (String bad:List.of("../config.json","Scripts/../config.json","Server/../../config.json","Server/file.exe","scripts/bad.lua")) {
            try { Updates.resource(bad); throw new AssertionError(); } catch(IOException expected) {}
        }
        Files.createDirectories(Updates.ROOT);
        var jar=next.jar();
        System.out.println("Downloading release 75");
        try(var out=Files.newOutputStream(jar)) {
            Updates.fetch(Updates.ASSETS+rel.tag()+"/grasscutter.jar",out,rel.size());
        }
        Updates.verify(next,jar);
        System.out.println("Real asset SHA-256, size, main class and commit passed");
        try { Updates.verify(new Updates.Release(76,"0".repeat(64),next.size(),next.commit()),jar);throw new AssertionError(); }
        catch(IOException expected){}
        String oldRev="cdf2bac831958a5a119bbcdde3210dcf5ffa5d89";
        Updates.put(Updates.REVISION,oldRev);
        var modified=Path.of("resources/Scripts/Scene/20412/scene20412.lua");
        Updates.put(modified,"old test file");
        var changes=Updates.changes(oldRev,Updates.BASE_RES);
        check(changes.size()==3);
        var plan=new Updates.Plan(Updates.ORIGINAL,oldRev,Updates.BASE_RES,changes,UUID.randomUUID().toString());
        Updates.stage(plan);
        System.out.println("Three real changed files downloaded and verified");
        check(Files.readString(modified).equals("old test file"));
        var trial=new Updates.Plan(next,plan.from(),plan.to(),plan.files(),plan.id());
        Updates.put(Updates.PENDING,Updates.JSON.toJson(trial));
        Updates.prepare();
        check(Updates.testing && Updates.running.build()==76 && !Files.readString(modified).equals("old test file"));
        Updates.prepare();
        check(!Updates.testing && Updates.running.build()==75 && Files.readString(modified).equals("old test file"));
        System.out.println("Simulated interrupted startup restored both components");
        var retry=new Updates.Plan(next,plan.from(),plan.to(),plan.files(),UUID.randomUUID().toString());
        for (var change : retry.files()) Updates.copy(plan.folder().resolve("new").resolve(change.name()),
                retry.folder().resolve("new").resolve(change.name()));
        Updates.put(Updates.PENDING,Updates.JSON.toJson(retry));
        Updates.prepare();
        Updates.healthy();
        check(Updates.installed().equals(next) && Updates.revision().equals(Updates.BASE_RES));
        System.out.println("Activation and persistence passed");
    }
}
