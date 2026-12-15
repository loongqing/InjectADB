# InjectADB + VirtualShizuku

InjectADB is a generic in-container injection bus for Android sandbox
containers (developed against PixelBox / PixelBlackBox). VirtualShizuku is
the Shizuku-compatible layer built on top of it: it impersonates the Shizuku
protocol inside the container and replicates ADB/shell semantics as
completely as container injection allows, so existing Shizuku-based apps can
run against virtual apps without host root or ADB.

## Ground rules

- The existing PixelBlackBox project is **not modified** by this repository.
  Integration happens through the contract in
  `docs/INTEGRATION_PIXELBLACKBOX.md`, in a separate integration fork/build.
- Baseline is the privacy-enhanced PixelBox codebase (`develop`): its proxy
  layers (IOCore, provider scope filtering, package/activity/clipboard/
  window proxies, native network hooks, audit log) are the interception
  points InjectADB needs.
- Standard vs privacy PixelBox are **one codebase, two policy profiles**,
  not two forks. InjectADB is a separate module that only depends on core
  abstractions and a policy query interface.
- VirtualShizuku is a container-internal compatibility layer. It replicates
  ADB/Shizuku *semantics* for virtual apps; it does not grant host
  shell/root privilege and must not become a bypass around privacy policy.

## Modules

| Module | Role |
|---|---|
| `injectadb-api` | Pure-Java contracts: policy engine, virtual AMS/PMS, injection bus, shell command routing. No Android dependencies, unit-testable on the JVM. |
| `virtualshizuku` | Shizuku protocol impersonation (`IShizukuService`, permission flow, `bindUserService`, `newProcess`) + Virtual Shell. |
| `virtualshizuku-android` | Android binder surface: `IShizukuService` binder, provider/dex delivery, permission prompt bridge, `IRemoteProcess`. |
| `integration-pixelblackbox` | Adapter from BlackBoxCore to the `VirtualContainer` contract. |
| `smoke` | On-device protocol smoke APK built without Gradle. |
| `compat` | Compatibility matrix and per-app test notes for real Shizuku apps. |

## Status

Protocol impersonation, Virtual Shell, policy gate, UserService loading
and the PixelBlackBox adapter are implemented and unit/smoke tested.
The same modules are embedded in the UtopiaGalaxy/VirtualShizuku
integration build; this repository is the standalone module copy, so keep
the shared source paths in sync.

Known remaining work: per-descriptor `transactRemote` handlers, agent
DeviceBridge (input/screenshot/UI tree), persistent package freeze/hide
and grant/AppOps container APIs, a real foreground-package feed, and
device verification of GKD external-storage handling. See
`docs/STEPS_4_TO_8.md` and `docs/ROADMAP.md`.
