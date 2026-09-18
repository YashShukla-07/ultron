import java.util.List;
import java.util.Map;

public class SecurityTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    public static void fileaccess_rootsAndPlannerHint() {
        FileAccess fa = new FileAccess();
        String cwd = java.nio.file.Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize().toString();
        boolean hasCwd = fa.roots().stream().anyMatch(r -> r.toString().equals(cwd));
        check("fileaccess: the current project (cwd) is an allowed root", hasCwd);
        check("fileaccess: accessibleFolders is populated for the planner + names the cwd",
            !FileAccess.accessibleFolders().isBlank() && FileAccess.accessibleFolders().contains(cwd));
        // the fix for "the path src isn't a folder": a relative path resolves to the EXISTING match, not the
        // first allowed root's non-existent one (Tests runs from the project root, which has a real src/).
        java.nio.file.Path resolvedSrc = fa.resolve("src");
        check("fileaccess: relative 'src' resolves to the existing project src (not a non-existent root)",
            resolvedSrc != null && java.nio.file.Files.exists(resolvedSrc) && resolvedSrc.toString().equals(cwd + "/src"));
    }
    // Seema (सीमा): the self-upgrade boundary - Vyom is free INSIDE his own domain, needs permission OUTSIDE.
    public static void seema_boundary() {
        String ws   = AppDirs.workspace();
        String cwd  = System.getProperty("user.dir");
        String home = System.getProperty("user.home");
        check("seema: a workspace path is inside", Seema.inside(ws + "/plugins/Foo.java"));
        check("seema: the project's own source (cwd) is inside", Seema.inside(cwd + "/src/mind/Atma.java"));
        check("seema: /tmp scratch is inside", Seema.inside("/tmp/vyom-x") && Seema.inside("/private/tmp/y"));
        check("seema: a home path outside the project is OUTSIDE", Seema.outside(home + "/Desktop/secret.txt"));
        check("seema: system paths are OUTSIDE", Seema.outside("/Applications/Safari.app") && Seema.outside("/etc/hosts"));
        check("seema: null/blank fails closed (outside)", Seema.outside(null) && Seema.outside(""));
        check("seema: allInside is true only when every path is inside",
            Seema.allInside(java.util.List.of(ws + "/a", cwd + "/b")) && !Seema.allInside(java.util.List.of(ws + "/a", "/etc/x")));
        check("seema: anyOutside catches a single outside path",
            Seema.anyOutside(java.util.List.of(ws + "/a", "/etc/x")) && !Seema.anyOutside(java.util.List.of(ws + "/a")));
        check("seema: an empty list is vacuously inside", Seema.allInside(java.util.List.of()) && !Seema.anyOutside(java.util.List.of()));
    }
    // self.train (#4 part B): the opt-in retrain trigger. DANGEROUS-gated (never autonomous), gated on
    // Apple-Silicon macOS + an in-boundary pipeline + enough data; orchestration tested WITHOUT ever training.
    public static void train_tool_gates() {
        java.nio.file.Path anySh = java.nio.file.Path.of("/x/train.sh"), anyData = java.nio.file.Path.of("/x/d.jsonl");
        check("train: non-macOS is blocked", TrainTool.preflight(anySh, anyData, "Linux", "amd64", 20) != null);
        check("train: non-Apple-Silicon is blocked", TrainTool.preflight(anySh, anyData, "Mac OS X", "x86_64", 20) != null);
        check("train: a missing pipeline is blocked", TrainTool.preflight(anySh, anyData, "Mac OS X", "aarch64", 20) != null);
        try {
            java.nio.file.Path data = java.nio.file.Files.createTempFile("vyom-train", ".jsonl");
            StringBuilder rows = new StringBuilder();
            for (int i = 0; i < 25; i++) rows.append("{\"messages\":[]}\n");
            java.nio.file.Files.writeString(data, rows.toString());
            check("train: countRows counts non-blank lines", TrainTool.countRows(data) == 25);
        } catch (Exception e) { check("train: countRows threw " + e, false); }

        // the REAL pipeline sits inside the boundary (project cwd): clear to run with a low floor, blocked with a high one
        java.nio.file.Path realSh = java.nio.file.Path.of(System.getProperty("user.dir"), "models", "train", "train.sh");
        java.nio.file.Path realData = java.nio.file.Path.of(System.getProperty("user.dir"), "models", "train", "data", "train.jsonl");
        if (java.nio.file.Files.exists(realSh)) {
            check("train: real in-boundary pipeline + enough rows -> clear to run",
                TrainTool.preflight(realSh, realData, "Mac OS X", "aarch64", 20) == null);
            check("train: too few rows is blocked (guidance to grow data)",
                TrainTool.preflight(realSh, realData, "Mac OS X", "aarch64", 100000) != null);
        }

        Tool t = new TrainTool(null);
        check("train: self.train is DANGEROUS (always gated, never autonomous)",
            t.name().equals("self.train") && t.risk() == Tool.Risk.DANGEROUS);

        // orchestration with a FAKE launcher - no real training ever runs
        TrainTool tt = new TrainTool(null);
        int[] calls = {0};
        String okr = tt.runPipeline(p -> { calls[0]++; return 0; }, s -> {});
        check("train: runPipeline runs fine-tune + fuse and reports done", calls[0] == 2 && okr.contains("done"));
        int[] calls2 = {0};
        String failr = tt.runPipeline(p -> { calls2[0]++; return calls2[0] == 1 ? 7 : 0; }, s -> {});
        check("train: a failed fine-tune short-circuits (fuse NOT run)", calls2[0] == 1 && failr.contains("exit 7"));
    }
    public static void checkpoints_snapshotAndRestore() {
        try {
            java.nio.file.Path store = java.nio.file.Files.createTempDirectory("vyom-ckpt");
            java.nio.file.Path work  = java.nio.file.Files.createTempDirectory("vyom-ckpt-work");
            FileAccess access = new FileAccess();
            access.allow(work.toString());              // temp dir isn't a default root - allow it
            Checkpoints ck = new Checkpoints(access, store);

            check("checkpoints: empty store reads cleanly", ck.list(10).equals("no checkpoints yet"));

            // a read-only tool is never snapshotted
            java.nio.file.Path f = work.resolve("note.txt");
            java.nio.file.Files.writeString(f, "original");
            ck.snapshotBefore("fs.read", Map.of("path", f.toString()));
            check("checkpoints: read-only tool takes no snapshot", ck.list(10).equals("no checkpoints yet"));

            // simulate an fs.edit: snapshot current bytes, THEN the tool changes the file
            ck.snapshotBefore("fs.edit", Map.of("path", f.toString()));
            java.nio.file.Files.writeString(f, "changed");
            String editId = TestHelpers.firstToken(ck.list(10));
            check("checkpoints: a mutation is snapshotted", editId != null && !editId.isBlank());
            check("checkpoints: diff reports a difference",
                ck.diff(editId).ok() && !ck.diff(editId).output().equals("no differences"));

            // restore rolls the file back to its pre-edit bytes
            ToolResult r = ck.restore(editId);
            check("checkpoints: restore succeeds", r.ok());
            check("checkpoints: file is rolled back to the saved state",
                java.nio.file.Files.readString(f).equals("original"));

            // a brand-new file: snapshot records a 'create', and restore UNDOES the creation by deleting it
            java.nio.file.Path made = work.resolve("made.txt");
            ck.snapshotBefore("fs.write", Map.of("path", made.toString()));
            java.nio.file.Files.writeString(made, "vyom made this");   // the tool creates it
            String createId = TestHelpers.firstToken(ck.list(10));                 // newest entry is the create
            check("checkpoints: creating a new file is recorded as a create",
                ck.list(10).lines().findFirst().orElse("").contains("create"));
            check("checkpoints: restoring a create deletes the file Vyom made",
                ck.restore(createId).ok() && !java.nio.file.Files.exists(made));

            // a bad id is refused, not a crash
            check("checkpoints: unknown id fails cleanly", !ck.restore("nope-123").ok());

            // the tool surface: WRITE (restore mutates -> gated), needs an op
            Tool tool = new CheckpointTool(ck);
            check("checkpoint tool: name + WRITE risk", tool.name().equals("checkpoint") && tool.risk() == Tool.Risk.WRITE);
            check("checkpoint tool: needs op", !tool.run(Map.of()).ok());
            check("checkpoint tool: list op works", tool.run(Map.of("op", "list")).ok());
        } catch (Exception e) { check("checkpoints: no exception (" + e + ")", false); }
    }
    public static void selfTool_safety() {
        // -- validation: names --
        check("self: rejects uppercase/dotted/short names",
            SelfTool.validate("Bad", "write", "d", "echo {x}") != null
            && SelfTool.validate("fs.zap", "write", "d", "echo {x}") != null
            && SelfTool.validate("a", "write", "d", "echo {x}") != null
            && SelfTool.validate(null, "write", "d", "echo {x}") != null);
        check("self: accepts a plain safe tool", SelfTool.validate("wordcount", "write", "count words", "wc -w {path}") == null);

        // -- validation: command allowlist --
        check("self: rejects non-allowlisted executables (rm/curl/python/awk/sed/find/bash)",
            SelfTool.validate("t", "write", "d", "rm {path}") != null
            && SelfTool.validate("t", "write", "d", "curl {url}") != null
            && SelfTool.validate("t", "write", "d", "python {f}") != null
            && SelfTool.validate("t", "write", "d", "awk {p}") != null
            && SelfTool.validate("t", "write", "d", "sed {p}") != null
            && SelfTool.validate("t", "write", "d", "find {p}") != null
            && SelfTool.validate("t", "write", "d", "bash {p}") != null);

        // -- validation: no shell plumbing --
        check("self: rejects shell metacharacters (; | & $ ` < > \\ ( ) )",
            SelfTool.validate("t", "write", "d", "echo {x} ; rm -rf /") != null
            && SelfTool.validate("t", "write", "d", "echo {x} | cat") != null
            && SelfTool.validate("t", "write", "d", "echo {x} && echo y") != null
            && SelfTool.validate("t", "write", "d", "echo $HOME") != null
            && SelfTool.validate("t", "write", "d", "echo `id`") != null
            && SelfTool.validate("t", "write", "d", "cat {x} > /tmp/z") != null
            && SelfTool.validate("t", "write", "d", "echo $(whoami)") != null);

        // -- validation: denylist + secret paths, even embedded --
        check("self: denylist catches dangerous/secret terms",
            SelfTool.validate("t", "write", "d", "cat keys.env") != null
            && SelfTool.validate("t", "write", "d", "cat {p}/.ssh") != null
            && SelfTool.validate("t", "write", "d", "sudo echo hi") != null);

        // -- validation: placeholder discipline --
        check("self: placeholder must stand alone (no cat {d}/x)",
            SelfTool.validate("t", "write", "d", "cat {d}/x.txt") != null);
        check("self: stray braces rejected", SelfTool.validate("t", "write", "d", "echo }{ {x}") != null);
        check("self: command can't start with a placeholder", SelfTool.validate("t", "write", "d", "{cmd} hi") != null);

        // -- risk floor: never SAFE --
        check("self: risk clamped to at least WRITE",
            SelfTool.clampRisk("safe") == Tool.Risk.WRITE && SelfTool.clampRisk(null) == Tool.Risk.WRITE
            && SelfTool.clampRisk("garbage") == Tool.Risk.WRITE && SelfTool.clampRisk("dangerous") == Tool.Risk.DANGEROUS);

        // -- escaping neutralises injection at the string level --
        check("self: escape wraps a value as one inert single-quoted word",
            SelfTool.escape("; rm -rf ~").equals("'; rm -rf ~'"));
        check("self: escape handles an embedded single quote safely",
            SelfTool.escape("a'b").equals("'a'\\''b'"));

        // -- value guard --
        check("self: arg value naming a secret path is refused",
            SelfTool.unsafeValue("/Users/x/vyom-workspace/keys.env") != null
            && SelfTool.unsafeValue("~/.ssh/id_rsa") != null
            && SelfTool.unsafeValue("just some text") == null);

        // -- build: args extracted, arg cap enforced --
        Backends backends = new Backends();
        backends.add(new LocalBackend());
        SelfTool good = SelfTool.build("wc2", "write", "count", "wc -w {path}", backends);
        check("self: build extracts args + is at least WRITE", good != null && good.argNames().equals(List.of("path"))
            && good.risk() == Tool.Risk.WRITE && good.name().equals("wc2"));
        check("self: build rejects a bad tool", SelfTool.build("t", "write", "d", "rm {x}", backends) == null);

        // -- parse re-validation (what SelfToolLoader.load relies on): a bad stored line is dropped --
        check("self: parse accepts a good stored line", SelfTool.parse("greet | WRITE | say hi | echo {msg}", backends) != null);
        check("self: parse rejects a tampered dangerous line", SelfTool.parse("evil | WRITE | x | rm -rf {p}", backends) == null);
        check("self: parse clamps a SAFE stored line up to WRITE",
            SelfTool.parse("xx | SAFE | d | echo {a}", backends).risk() == Tool.Risk.WRITE);

        // -- THE crown-jewel: a real end-to-end run proving a malicious arg value CANNOT inject shell --
        try {
            java.nio.file.Path sentinel = java.nio.file.Files.createTempDirectory("vyom-selftool").resolve("PWNED");
            SelfTool echo = SelfTool.build("echoit", "write", "echo", "echo {msg}", backends);
            String attack = "; touch " + sentinel + " ; echo owned";
            ToolResult r = echo.run(java.util.Map.of("msg", attack));
            check("self: injection attempt runs harmlessly (echo succeeds)", r.ok());
            check("self: the injected `touch` NEVER executed (no sentinel file)", !java.nio.file.Files.exists(sentinel));
            check("self: the attack string is treated as literal data", r.output() != null && r.output().contains("; touch"));
        } catch (Exception e) { check("self: injection test threw " + e, false); }

        // -- tool.create wiring: DANGEROUS, guarded, refuses collisions BEFORE writing anything --
        Registry reg = new Registry();
        Tool create = new ToolCreateTool(reg, backends);
        check("self: tool.create is DANGEROUS (gated) + needs op", create.risk() == Tool.Risk.DANGEROUS && !create.run(Map.of()).ok());
        check("self: tool.create surfaces the exact validation reason",
            !create.run(Map.of("op", "create", "name", "t", "risk", "write", "description", "d", "command", "rm {x}")).ok());
        reg.register(SelfTool.build("taken", "write", "d", "echo {x}", backends));
        check("self: tool.create refuses to shadow an existing tool",
            !create.run(Map.of("op", "create", "name", "taken", "risk", "write", "description", "d", "command", "echo {y}")).ok());
        check("self: tool.create remove of an absent tool fails cleanly",
            !create.run(Map.of("op", "remove", "name", "definitely-not-a-real-self-tool-xyz")).ok());
    }
}
