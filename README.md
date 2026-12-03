# تأمين التطبيقات (have-nothing)

Android app: pick certain installed apps and protect them with a password, so uninstalling
them (from Settings, the launcher, or anywhere else) asks for that password first instead of
going straight through.

## How it works

- `MainActivity` — set a password once, then pick which installed apps are "protected".
- `GuardService` (an Accessibility Service) — watches for the system's own uninstall
  confirmation dialog. When it matches a protected app, it cancels that dialog and shows this
  app's own password prompt instead; a correct password re-opens the uninstall dialog so the
  user can confirm it normally.

## Real limitation, stated plainly

There is no official Android API a normal app can use to make this airtight. The only way to
truly block any app's uninstall (`DevicePolicyManager.setUninstallBlocked`) needs **Device
Owner** mode, which can only be granted via `adb shell dpm set-device-owner <component>` on a
freshly reset device with no accounts added yet — a deliberate, one-time setup step, not
something this app can turn on by itself after normal installation.

What's built here is the realistic, no-special-setup version: an Accessibility Service that
intercepts the system's uninstall dialog. It works for the normal ways people uninstall an
app, but isn't unbeatable — someone could, in principle, turn off this app's Accessibility
permission first. Device Owner mode (see above) is the option to pursue later if a fully
tamper-proof version becomes necessary.
