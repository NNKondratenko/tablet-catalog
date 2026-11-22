# The device-admin receiver is referenced only from the manifest and from adb
# (dpm set-device-owner ru.nnk.tabletcatalog/.kiosk.KioskAdminReceiver): keep its name.
-keep class ru.nnk.tabletcatalog.kiosk.KioskAdminReceiver
