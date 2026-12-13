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
| `injectadb-client` | Code injected into every virtual process at startup. Hooks Shizuku service acquisition, input, UI tree, screenshot. (planned) |
| `virtualshizuku` | Shizuku protocol impersonation (`IShizukuService`, permission flow, `bindUserService`, `newProcess`) + Virtual Shell. |
| `compat` | Compatibility matrix and per-app test notes for real Shizuku apps. |

## Status

Design + API contracts. Next: audit PixelBlackBox injection points and
virtual service surface (needs repository access), then protocol
impersonation MVP. See `docs/ROADMAP.md`.
