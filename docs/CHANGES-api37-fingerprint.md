# API 37 build fix: IFingerprintManagerProxy

Error: `:Bcore:compileReleaseJavaWithJavac` - cannot find symbol `Context.FINGERPRINT_SERVICE` (3 places).

Cause: the API 37 SDK no longer exposes `Context.FINGERPRINT_SERVICE`.

Fix: `IFingerprintManagerProxy.java` uses its own constant `"fingerprint"` (same service name), and the unused `Context` import is removed.
No other code changed.
