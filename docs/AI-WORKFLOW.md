# Pixel AOD testing workflow

## OnePlus 12 (OP12) device tests

The owner of this shared OP12 explicitly allows tests and screen recordings to interrupt their phone use. A lit screen or an active app is not a reason to pause, skip checks, or ask again. If the foreground changes, return to the test screen and verify the target before sending gestures.

- Coordinate with other ColorOSNative and Pixel AOD sessions. Check `D:/tmp/op12_wake_collab.md` and claim `D:/tmp/op12_device_lock.json` only when `owner=free`. Use `colorosnative` for ColorOSNative or `pixel_aod` for Pixel AOD. Only the holder may operate the phone. Wait for the other session to release it, then resume automatically.
- At the end of every device test session, even after a failed check, restore temporary settings and explicitly send `KEYCODE_SLEEP` to OP12. Verify `mWakefulness=Dozing` or `Asleep` with `dumpsys power` before releasing the lock. AOD may remain visible. **Screen-off tells the owner testing is finished.** Report any failure to confirm sleep, release your own lock, and notify the waiting session.
