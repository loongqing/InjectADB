package dev.injectadb.virtualshizuku;

import dev.injectadb.api.Capability;
import dev.injectadb.api.PolicyEngine;
import dev.injectadb.api.ShellCommandHandler;
import dev.injectadb.api.VirtualContainer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Virtual Shell: parses ADB-style command lines and routes them to the
 * container's virtual services. Never executes a host shell.
 *
 * Identity presented to callers is the virtual shell role (uid 2000),
 * matching what Shizuku-based apps expect from a shell-uid daemon.
 */
public final class VirtualShell {
    public static final int VIRTUAL_SHELL_UID = 2000;

    /** Sink for input/screenshot/UI-tree operations routed to injected clients. */
    public interface DeviceSink {
        ShellCommandHandler.ShellResult input(String[] args);
        ShellCommandHandler.ShellResult screencap(String[] args);
        ShellCommandHandler.ShellResult uiDump(String[] args);
    }

    private final VirtualContainer container;
    private final PolicyEngine policy;
    private final DeviceSink device;
    private final Map<String, String> settings = new HashMap<>();
    private final Map<String, String> properties = new HashMap<>();

    public VirtualShell(VirtualContainer container, PolicyEngine policy, DeviceSink device) {
        this.container = container;
        this.policy = policy;
        this.device = device;
    }

    public ShellCommandHandler.ShellResult execute(String requestingPackage, String commandLine) {
        StringBuilder stdout = new StringBuilder();
        int exit = 0;
        for (String segment : ShellParser.splitSegments(commandLine)) {
            ShellCommandHandler.ShellResult r = executeSegment(requestingPackage, segment);
            stdout.append(r.stdout);
            if (r.exitCode != 0) {
                return new ShellCommandHandler.ShellResult(r.exitCode, stdout.toString(), r.stderr);
            }
            exit = r.exitCode;
        }
        return new ShellCommandHandler.ShellResult(exit, stdout.toString(), "");
    }

    private ShellCommandHandler.ShellResult executeSegment(String pkg, String segment) {
        List<String> tokens = ShellParser.tokenize(segment);
        if (tokens.isEmpty()) return ShellCommandHandler.ShellResult.ok("");
        String cmd = tokens.get(0);
        String[] args = tokens.subList(1, tokens.size()).toArray(new String[0]);

        Capability cap = capabilityFor(cmd, args);
        PolicyEngine.Decision decision = policy.check(pkg, cap, segment);
        policy.audit(pkg, cap, segment, decision);
        if (decision == PolicyEngine.Decision.DENY) {
            return ShellCommandHandler.ShellResult.error("Permission denied: " + segment + "\n");
        }
        // CONFIRM_WITH_USER is resolved by the integration layer before
        // dispatch in production; the pure-Java core treats it as deny
        // until a confirmation callback is wired in.
        if (decision == PolicyEngine.Decision.CONFIRM_WITH_USER) {
            return ShellCommandHandler.ShellResult.error("Confirmation required: " + segment + "\n");
        }

        switch (cmd) {
            case "echo": return ok(String.join(" ", args) + "\n");
            case "whoami": return ok("shell\n");
            case "id": return ok("uid=" + VIRTUAL_SHELL_UID + "(shell) gid=" + VIRTUAL_SHELL_UID
                    + "(shell) groups=" + VIRTUAL_SHELL_UID + "(shell)\n");
            case "pm": return pm(pkg, args);
            case "am": return am(pkg, args);
            case "cmd": return cmd(pkg, args);
            case "settings": return settings(args);
            case "getprop": return ok(properties.getOrDefault(args.length > 0 ? args[0] : "", "") + "\n");
            case "setprop":
                if (args.length >= 2) properties.put(args[0], args[1]);
                return ok("");
            case "input": return device != null ? device.input(args) : unsupported(cmd);
            case "screencap": return device != null ? device.screencap(args) : unsupported(cmd);
            case "uiautomator": return device != null ? device.uiDump(args) : unsupported(cmd);
            case "dumpsys": return dumpsys(pkg, args);
            default: return unsupported(cmd);
        }
    }

    private Capability capabilityFor(String cmd, String[] args) {
        switch (cmd) {
            case "pm":
                if (args.length > 0 && (args[0].equals("install") || args[0].equals("uninstall")))
                    return Capability.PACKAGE_INSTALL;
                if (args.length > 0 && (args[0].equals("enable") || args[0].equals("disable")
                        || args[0].equals("disable-user") || args[0].equals("suspend")))
                    return Capability.PACKAGE_FREEZE;
                return Capability.PACKAGE_VISIBILITY;
            case "am": return Capability.APP_SCHEDULING;
            case "input": return Capability.INPUT_INJECTION;
            case "screencap": return Capability.SCREENSHOT;
            case "uiautomator": return Capability.UI_TREE;
            case "settings": return Capability.SETTINGS_WRITE;
            default: return Capability.SHELL_COMMANDS;
        }
    }

    private ShellCommandHandler.ShellResult pm(String pkg, String[] args) {
        if (args.length == 0) return error("pm: no subcommand\n");
        switch (args[0]) {
            case "list": {
                StringBuilder sb = new StringBuilder();
                for (String p : container.listVirtualPackages(pkg)) sb.append("package:").append(p).append("\n");
                return ok(sb.toString());
            }
            case "path": {
                if (args.length < 2) return error("pm path: missing package\n");
                return container.listVirtualPackages(pkg).contains(args[1])
                        ? ok("package:/data/app/" + args[1] + "/base.apk\n")
                        : error("Package " + args[1] + " not found\n");
            }
            case "enable": case "disable": case "disable-user": case "suspend": case "unsuspend": {
                String target = lastArg(args);
                boolean frozen = !args[0].equals("enable") && !args[0].equals("unsuspend");
                return container.setPackageFrozen(pkg, target, frozen)
                        ? ok("Package " + target + " new state: " + (frozen ? "disabled" : "enabled") + "\n")
                        : error("Failed to change state of " + target + "\n");
            }
            case "clear": {
                String target = lastArg(args);
                return ok(container.forceStop(pkg, target) ? "Success\n" : "Failed\n");
            }
            case "install": {
                String apk = lastArg(args);
                return container.installPackage(pkg, container.resolveShellPath(pkg, apk))
                        ? ok("Success\n") : error("Failure [INSTALL_FAILED]\n");
            }
            default: return unsupported("pm " + args[0]);
        }
    }

    private ShellCommandHandler.ShellResult am(String pkg, String[] args) {
        if (args.length == 0) return error("am: no subcommand\n");
        switch (args[0]) {
            case "start": {
                String component = valueAfter(args, "-n");
                if (component == null) return unsupported("am start (only -n component so far)");
                String[] parts = component.split("/", 2);
                boolean started = container.startActivity(pkg, parts[0], parts.length > 1 ? parts[1] : null);
                return started ? ok("Starting: Intent { cmp=" + component + " }\n")
                               : error("Error: Activity not started\n");
            }
            case "force-stop": {
                String target = lastArg(args);
                container.forceStop(pkg, target);
                return ok("");
            }
            case "kill": case "kill-all": return ok("");
            default: return unsupported("am " + args[0]);
        }
    }

    private ShellCommandHandler.ShellResult cmd(String pkg, String[] args) {
        if (args.length >= 2 && args[0].equals("package")) {
            return pm(pkg, java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length >= 1 && args[0].equals("appops")) return unsupported("cmd appops");
        return unsupported("cmd " + String.join(" ", args));
    }

    private ShellCommandHandler.ShellResult settings(String[] args) {
        // settings get|put|delete <namespace> <key> [value]
        if (args.length < 3) return error("settings: usage get|put|delete <namespace> <key> [value]\n");
        String key = args[1] + "/" + args[2];
        switch (args[0]) {
            case "get": return ok(settings.getOrDefault(key, "null") + "\n");
            case "put":
                if (args.length < 4) return error("settings put: missing value\n");
                settings.put(key, args[3]);
                return ok("");
            case "delete": settings.remove(key); return ok("");
            default: return unsupported("settings " + args[0]);
        }
    }

    private ShellCommandHandler.ShellResult dumpsys(String pkg, String[] args) {
        if (args.length > 0 && args[0].equals("package")) {
            StringBuilder sb = new StringBuilder();
            for (String p : container.listVirtualPackages(pkg)) sb.append("Package [").append(p).append("]\n");
            return ok(sb.toString());
        }
        if (args.length > 0 && args[0].equals("activity")) {
            String top = container.topPackage();
            return ok("topResumedActivity=" + (top == null ? "null" : top) + "\n");
        }
        return unsupported("dumpsys " + String.join(" ", args));
    }

    private static String lastArg(String[] args) { return args.length == 0 ? "" : args[args.length - 1]; }

    private static String valueAfter(String[] args, String flag) {
        for (int i = 0; i + 1 < args.length; i++) if (args[i].equals(flag)) return args[i + 1];
        return null;
    }

    private static ShellCommandHandler.ShellResult ok(String s) {
        return ShellCommandHandler.ShellResult.ok(s);
    }
    private static ShellCommandHandler.ShellResult error(String s) {
        return ShellCommandHandler.ShellResult.error(s);
    }
    private static ShellCommandHandler.ShellResult unsupported(String what) {
        return new ShellCommandHandler.ShellResult(127, "", "Unsupported in VirtualShizuku yet: " + what + "\n");
    }
}
