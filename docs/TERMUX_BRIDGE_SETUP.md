# Hub ↔ Termux bridge setup

This documents the optional Android RUN_COMMAND bridge. The current Hub UI does not invoke it; this setup alone does not connect BUDx or enable background execution.

## Requirements

- Install the official Termux app (the result callback API requires Termux 0.109.0 or newer; the project device inventory recorded 0.118.3).
- In Termux, edit `~/.termux/termux.properties` and set:

```properties
allow-external-apps=true
```

- Restart Termux after changing the property.
- In Android Settings → Apps → Hub → Permissions, grant **Run commands in Termux environment** (the manifest declares `com.termux.permission.RUN_COMMAND`; Android still requires the user to grant it).

## Security boundary

RUN_COMMAND can execute commands with the Termux app's user privileges and access files available to Termux. Do not pass arbitrary command paths or user-entered argument lists from UI, imports, shares, notifications, or network data. Any future UI integration must use a small reviewed allowlist of fixed scripts and fixed argument templates, show the exact operation to the user, and require an explicit confirmation for each run. Never execute imported text as a command.

## Result protocol

Termux returns a callback Intent containing a Bundle under the outer key `result`. The inner fields are `stdout`, `stderr`, `exitCode`, `err`, and `errmsg`. `err == -1` (Android `Activity.RESULT_OK`) means Termux handled the request without an internal error; the process itself succeeded only when `exitCode == 0` too.

## Current limitation

The bridge transport/parser is implemented, but there is no Hub UI caller or BUDx command allowlist yet. The initial exchange path remains Hub's exported files under shared `Download/Hub`, which Termux can access after `termux-setup-storage`.
