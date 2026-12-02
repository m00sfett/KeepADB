# Measurement summary: trusted Wi-Fi networks

Date of this summary: 2026-10-01. The measurements below are historical results and apply only to
the named builds and devices. They are no guarantee for all Android manufacturers.

## What was measured

- On AOSP emulators running Android API 30–36.1, the foreground service stayed active after a
  background start without ACCESS_BACKGROUND_LOCATION. Android masked the Wi-Fi identity; in
  allowlist mode KeepADB therefore blocked the automatic restore. From API 34 on, the service's
  location type was rejected on a background start and the service fell back to the connected-
  device type.
- With ACCESS_BACKGROUND_LOCATION, the Wi-Fi identity was readable in the checked AOSP emulator
  background starts. API 34 and newer accepted the location type in these runs.
- A real reboot of the Samsung Galaxy S20 FE running Android 13 with additional
  ACCESS_BACKGROUND_LOCATION let KeepADB read the Wi-Fi identity after the boot start and restore
  the Wifi-ADB endpoint. In this run the system boot receiver fired about two and a half minutes
  after the reboot.
- A foreground start with precise location access delivered the Wi-Fi identity on the tested S20 FE
  during later background work and with the display off. This covers the measured foreground origin
  of the service.

The logs document further comparison runs and corrections. They are preserved in the
[measurement archive](archive/trusted-networks-measurements-2026-09.md).

## Open limits

- There is no broad matrix across manufacturers, Android customizations and Wi-Fi drivers.
- The S20 FE run without ACCESS_BACKGROUND_LOCATION was influenced by an installed Quick Settings
  tile and therefore does not prove an independent counter-case.
- Adding a BSSID through the normal settings UI was not verified end to end for every measurement
  variant; some measured values came from a temporary test path.
- An accepted write attempt for Wifi-ADB is not, in every emulator, proof that Android actually
  turned the feature on. Android may still require its own confirmation.
- Boot time and the reaction after the first device unlock can differ depending on the Android
  version and manufacturer.

The current permission and fail-closed rule is described under
[Trusted networks](trusted-networks.md). This document describes measurement evidence and
measurement gaps, not a commitment for untested devices.
