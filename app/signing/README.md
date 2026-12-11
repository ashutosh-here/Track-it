# Shared debug signing key

`shared-debug.keystore` is a **public** debug key (store and key password `android`, alias
`androiddebugkey`, the same convention as Android's own debug key). It is committed on purpose
so every APK built by GitHub Actions has the same signature and installs over the previous one
without losing data. It protects nothing and must never be used for a store release.
