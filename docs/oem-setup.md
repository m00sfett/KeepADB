# Manufacturer restrictions on the permission grant

KeepADB needs `WRITE_SECURE_SETTINGS`, granted once through the ADB shell (on-device self-pairing,
the browser setup or `adb shell pm grant`). Some manufacturer builds add their own checks to that
grant. They are part of the operating system, not of KeepADB, and KeepADB cannot work around them.

The notes below collect **user reports** from public forums and project issues. They were not
reproduced on these devices by the KeepADB project, and builds change between versions. All three
setup paths run the same grant as the ADB shell, so a restriction that blocks one of them most
likely blocks the others as well. If you can confirm or update how your device behaves, share a
short report in [Device & OEM compatibility reports](https://github.com/m00sfett/KeepADB/discussions/1371)
(or via [keepadb.roteson.de/feedback](https://keepadb.roteson.de/feedback) without a GitHub account).

## Xiaomi, Redmi, POCO (MIUI, HyperOS)

- **Reported:** “USB debugging” alone is not enough. Developer options also have
  **“USB debugging (Security settings)”**, which allows granting permissions and simulating input
  over ADB. Without it, the grant is reported to fail with a permission denial.
- **Reported:** turning that switch on can require a signed-in Mi account.
- **Reported separately:** a HyperOS 2 user got
  `Neither user 2000 nor current process has android.permission.GRANT_RUNTIME_PERMISSIONS` with
  “USB debugging”, “Install via USB” and “USB debugging (Security settings)” all on. The discussion
  does not document how that case ended.

## OnePlus and OPPO (OxygenOS, ColorOS)

- **Reported:** on some builds, including Android 15, the grant is rejected even from the ADB shell
  with the same `GRANT_RUNTIME_PERMISSIONS` exception.
- **Suggested in a guide, not verified by the project:** turn on **“Disable permission
  monitoring”** in Developer options, force-stop KeepADB and grant again. Whether this helps on a
  given build is not established.

## Sources

- [Appium forum: WRITE_SECURE_SETTINGS on a Xiaomi device](https://discuss.appium.io/t/permission-denial-writing-to-settings-requires-android-permission-write-secure-settings-on-xiaomi-device/32095)
- [AirDroid help: “USB debugging (Security settings)” requires a Mi account](https://help.airdroid.com/hc/en-us/articles/360045329413-How-to-Enable-USB-debugging-on-Xiaomi)
- [gkd-kit discussion #767: grant error on Xiaomi 15, HyperOS 2.0.16](https://github.com/orgs/gkd-kit/discussions/767)
- [DroidWin: “Exception occurred while executing grant” guide](https://droidwin.com/exception-occurred-while-executing-grant-fix/)
- [adb-auto-enable issue #25: grant rejected on ColorOS 15](https://github.com/mouldybread/adb-auto-enable/issues/25)
