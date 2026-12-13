package dev.injectadb.api;

import java.util.List;

/**
 * The slice of the container core (PixelBox/PixelBlackBox) that InjectADB
 * depends on. Implemented by the integration build; InjectADB itself never
 * modifies the container project.
 */
public interface VirtualContainer {

    List<String> listVirtualPackages(String requestingPackage);

    boolean installPackage(String requestingPackage, String apkPath);

    boolean setPackageFrozen(String requestingPackage, String targetPackage, boolean frozen);

    boolean forceStop(String requestingPackage, String targetPackage);

    boolean startActivity(String requestingPackage, String targetPackage, String activityClass);

    /** Package name of the foreground virtual app, or null if none. */
    String topPackage();

    /** Map a shell-visible path to the real container-private path. */
    String resolveShellPath(String requestingPackage, String shellPath);
}
