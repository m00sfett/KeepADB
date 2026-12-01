# Manufacturer restrictions on the permission grant

KeepADB needs `WRITE_SECURE_SETTINGS`, granted once through the ADB shell (on-device self-pairing,
the browser setup or `adb shell pm grant`). Some manufacturer builds add their own checks to that
grant. They are part of the operating system, not of KeepADB, and KeepADB cannot work around them.

The notes below collect **user reports** from public forums and project issues. They were not
reproduced on these devices by the KeepADB project, and builds change between versions. All three
setup paths run the same grant as the ADB shell, so a restriction that blocks one of them most
likely blocks the others as well.

## Xiaomi, Redmi, POCO (MIUI, HyperOS)

- **Reported:** "USB debugging" alone is not enough. Developer options also have
  **“USB debugging (Security settings)”**, which allows granting permissions and simulating input
  over ADB. Without it, the grant fails with a `SecurityException`, for example
  `Neither user 2000 nor current process has android.permission.GRANT_RUNTIME_PERMISSIONS`.
- **Reported:** turning that switch on can require a signed-in Mi account and, on some builds, a SIM
  card.
- **Reported exception:** at least one HyperOS 2 user still got the error with every switch on.
  No reliable fix is known for that case.

## OnePlus and OPPO (OxygenOS, ColorOS)

- **Reported:** on some builds, including Android 15, the grant is rejected even from the ADB shell
  with the same `GRANT_RUNTIME_PERMISSIONS` exception.
- **Reported, not verified by the project:** turning on **“Disable permission monitoring”** in
  Developer options, then force-stopping KeepADB and granting again, helped some users. Turn the
  switch back off afterwards if you do not need it otherwise.
- **Reported:** older OxygenOS builds show a confirmation prompt on the phone during the grant;
  tap Allow and run the grant again.

## Sources

- [Appium forum: WRITE_SECURE_SETTINGS on a Xiaomi device](https://discuss.appium.io/t/permission-denial-writing-to-settings-requires-android-permission-write-secure-settings-on-xiaomi-device/32095)
- [AirDroid help: “USB debugging (Security settings)” requires a Mi account](https://help.airdroid.com/hc/articles/360045329413)
- [gkd-kit discussion #767: grant error on Xiaomi 15, HyperOS 2.0.16](https://github.blesdmm.dns-dynamic.net/orgs/gkd-kit/discussions/767)
- [DroidWin: fixing the WRITE_SECURE_SETTINGS grant error](https://droidwin.com/?p=46242)
