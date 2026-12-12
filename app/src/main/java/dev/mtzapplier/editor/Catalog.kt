package dev.mtzapplier.editor

/** Where theme drawables go inside a component. */
const val DRAWABLES = "res/drawable-xxhdpi"

/** One setting an editor screen shows, and the theme file it changes. */
sealed interface Field {
    val label: String

    /** A `<color>` in a component's theme values. */
    data class Color(val component: String, val name: String, override val label: String) : Field

    /** A `<dimen>` in dp, within [range]. */
    data class Dimen(val component: String, val name: String, override val label: String, val range: IntRange, val default: Int) : Field

    /** A `<bool>`. */
    data class Bool(val component: String, val name: String, override val label: String, val default: Boolean) : Field

    /** A picture at [path]; scaled to [width]×[height] when given. */
    data class Image(val path: String, override val label: String, val width: Int? = null, val height: Int? = null) : Field

    /** A sound, kept in the format it was picked in; [path] has no extension. */
    data class Sound(val path: String, override val label: String) : Field

    /** Any file, copied as is. */
    data class File(val path: String, override val label: String, val mime: String) : Field

    /** Hides a system icon by replacing it with a transparent picture. */
    data class Hide(val path: String, override val label: String) : Field
}

/** A group of [fields] under a heading. */
data class FieldGroup(val title: String, val fields: List<Field>, val note: String? = null)

/** A screen of the editor built from field groups. */
data class Section(
    val key: String,
    val title: String,
    val subtitle: String,
    val groups: List<FieldGroup>,
    /** Colors can have dark mode versions on this screen. */
    val darkMode: Boolean = false,
)

/**
 * The parts of HyperOS/MIUI a theme can change, the files and theme values that change them,
 * and the resource catalogue the advanced editors look names up in.
 */
object Catalog {
    const val SYSTEMUI = "com.android.systemui"
    const val HOME = "com.miui.home"
    const val FRAMEWORK = "framework-res"
    const val MIUI = "framework-miui-res"
    const val CONTACTS = "com.android.contacts"
    const val MMS = "com.android.mms"
    const val INCALL = "com.android.incallui"
    const val SETTINGS = "com.android.settings"

    const val WALLPAPER = "wallpaper/default_wallpaper.jpg"
    const val LOCK_WALLPAPER = "wallpaper/default_lock_wallpaper.jpg"
    const val ICONS = "icons"
    const val ICON_DIR = "$ICONS/$DRAWABLES"

    private fun sysui(name: String) = "$SYSTEMUI/$DRAWABLES/$name.png"

    val statusBar = Section(
        "statusbar", "Status bar & panels", "Colors, sizes and icons of the status bar, shade, Control Center, volume and navigation bar",
        listOf(
            FieldGroup(
                "Status bar",
                listOf(
                    Field.Color(SYSTEMUI, "status_bar_textColor", "Text and icons on light backgrounds"),
                    Field.Color(SYSTEMUI, "status_bar_textColor_darkmode", "Text and icons on dark backgrounds"),
                    Field.Color(SYSTEMUI, "status_bar_clock_color", "Clock"),
                    Field.Dimen(SYSTEMUI, "status_bar_clock_size", "Clock size", 10..22, 14),
                    Field.Dimen(SYSTEMUI, "status_bar_icon_size", "Icon size", 12..28, 18),
                ),
            ),
            FieldGroup(
                "Notification shade",
                listOf(
                    Field.Color(SYSTEMUI, "notification_panel_bg_color", "Background"),
                    Field.Color(SYSTEMUI, "notification_bg_color", "Notification cards"),
                    Field.Color(SYSTEMUI, "notification_title_color", "Titles"),
                    Field.Color(SYSTEMUI, "notification_text_color", "Text"),
                    Field.Dimen(SYSTEMUI, "notification_corner_radius", "Card corner radius", 0..40, 20),
                ),
            ),
            FieldGroup(
                "Control Center",
                listOf(
                    Field.Color(SYSTEMUI, "qs_background_color", "Background"),
                    Field.Color(SYSTEMUI, "qs_tile_bg_color", "Tile, off"),
                    Field.Color(SYSTEMUI, "qs_tile_bg_active_color", "Tile, on"),
                    Field.Color(SYSTEMUI, "qs_tile_icon_color", "Tile icons, off"),
                    Field.Color(SYSTEMUI, "qs_tile_icon_active_color", "Tile icons, on"),
                    Field.Color(SYSTEMUI, "qs_brightness_slider_color", "Brightness slider"),
                    Field.Dimen(SYSTEMUI, "qs_tile_corner_radius", "Tile corner radius", 0..40, 22),
                ),
            ),
            FieldGroup(
                "Volume panel",
                listOf(
                    Field.Color(SYSTEMUI, "miui_volume_bg_color", "Background"),
                    Field.Color(SYSTEMUI, "miui_volume_progress_color", "Level"),
                    Field.Color(SYSTEMUI, "miui_volume_icon_color", "Icons"),
                    Field.Dimen(SYSTEMUI, "miui_volume_width", "Width", 40..90, 64),
                ),
            ),
            FieldGroup(
                "Navigation bar",
                listOf(
                    Field.Color(SYSTEMUI, "navigation_bar_bg_color", "Background"),
                    Field.Color(SYSTEMUI, "navigation_bar_icon_color", "Buttons"),
                    Field.Color(SYSTEMUI, "navigation_handle_color", "Gesture handle"),
                    Field.Image(sysui("ic_sysbar_back"), "Back button", 96, 96),
                    Field.Image(sysui("ic_sysbar_home"), "Home button", 96, 96),
                    Field.Image(sysui("ic_sysbar_recent"), "Recents button", 96, 96),
                ),
            ),
            FieldGroup(
                "Your own status bar icons",
                listOf(
                    *(0..4).map { Field.Image(sysui("stat_sys_wifi_signal_$it"), "Wi-Fi, $it bars", 72, 72) }.toTypedArray(),
                    *(0..5).map { Field.Image(sysui("stat_sys_signal_$it"), "Mobile signal, $it bars", 72, 72) }.toTypedArray(),
                    Field.Image(sysui("stat_sys_battery"), "Battery", 72, 72),
                    Field.Image(sysui("stat_sys_battery_charge"), "Battery, charging", 72, 72),
                    Field.Image(sysui("stat_sys_data_bluetooth"), "Bluetooth", 72, 72),
                    Field.Image(sysui("stat_sys_alarm"), "Alarm", 72, 72),
                ),
            ),
        ),
        darkMode = true,
    )

    val launcher = Section(
        "launcher", "Launcher", "Icon labels, folders and the app drawer",
        listOf(
            FieldGroup(
                "Icon labels",
                listOf(
                    Field.Color(HOME, "icon_title_text", "Label color"),
                    Field.Color(HOME, "icon_title_text_shadow", "Label shadow"),
                    Field.Dimen(HOME, "icon_title_text_size", "Label size", 8..18, 12),
                    Field.Bool(HOME, "config_hide_icon_title", "Hide labels", false),
                ),
            ),
            FieldGroup(
                "Folders and drawer",
                listOf(
                    Field.Color(HOME, "folder_background_color", "Folder background"),
                    Field.Color(HOME, "folder_title_color", "Folder title"),
                    Field.Color(HOME, "app_drawer_bg_color", "App drawer background"),
                    Field.Color(HOME, "search_bar_bg_color", "Search bar"),
                    Field.Image("$HOME/$DRAWABLES/folder_icon_bg.png", "Folder icon background", 192, 192),
                ),
            ),
            FieldGroup(
                "Recents",
                listOf(
                    Field.Color(HOME, "recents_bg_color", "Background"),
                    Field.Image("$HOME/$DRAWABLES/recents_bg.png", "Background picture", 1080, 2400),
                ),
            ),
        ),
        darkMode = true,
    )

    val fingerprint = Section(
        "fingerprint", "Fingerprint", "The in-display fingerprint icon and its unlock animation",
        listOf(
            FieldGroup(
                "Icon",
                listOf(
                    Field.Image(sysui("gxzw_icon_normal"), "Fingerprint icon", 240, 240),
                    Field.Image(sysui("gxzw_icon_light"), "Icon while pressed", 240, 240),
                    Field.Color(SYSTEMUI, "gxzw_icon_color", "Icon tint"),
                ),
            ),
            FieldGroup(
                "Unlock animation",
                (0..9).map { Field.Image(sysui("gxzw_anim_light_%02d".format(it)), "Frame ${it + 1}", 360, 360) },
                note = "Frames play in order while the finger is down. Leave the rest empty for a shorter animation.",
            ),
        ),
    )

    val sounds = Section(
        "sounds", "Sounds & boot", "Ringtones, notification and system sounds, and the boot animation",
        listOf(
            FieldGroup(
                "Ringtones",
                listOf(
                    Field.Sound("ringtones/ringtone", "Ringtone"),
                    Field.Sound("ringtones/notification", "Notification"),
                    Field.Sound("ringtones/alarm", "Alarm"),
                ),
            ),
            FieldGroup(
                "System sounds",
                listOf(
                    Field.Sound("audio/ui/Lock", "Lock"),
                    Field.Sound("audio/ui/Unlock", "Unlock"),
                    Field.Sound("audio/ui/Charging", "Charger connected"),
                    Field.Sound("audio/ui/Effect_Tick", "Touch"),
                    Field.Sound("audio/ui/camera_click", "Camera shutter"),
                ),
            ),
            FieldGroup(
                "Boot animation",
                listOf(Field.File("boots/bootanimation.zip", "Boot animation (bootanimation.zip)", "application/zip")),
                note = "Only some system versions play a theme's boot animation.",
            ),
        ),
    )

    val otherApps = Section(
        "apps", "Other screens", "Contacts, dialer, Messaging, call screen, power menu and app backgrounds",
        listOf(
            FieldGroup(
                "Contacts & dialer",
                listOf(
                    Field.Color(CONTACTS, "window_background", "Background color"),
                    Field.Image("$CONTACTS/$DRAWABLES/window_bg.png", "Background picture", 1080, 2400),
                    Field.Image("$CONTACTS/$DRAWABLES/dialer_bg.png", "Dialer background", 1080, 2400),
                    Field.Color(CONTACTS, "dialer_digit_color", "Dial pad digits"),
                ),
            ),
            FieldGroup(
                "Messaging",
                listOf(
                    Field.Color(MMS, "window_background", "Background color"),
                    Field.Image("$MMS/$DRAWABLES/window_bg.png", "Background picture", 1080, 2400),
                    Field.Color(MMS, "bubble_in_color", "Received bubbles"),
                    Field.Color(MMS, "bubble_out_color", "Sent bubbles"),
                ),
            ),
            FieldGroup(
                "Call screen",
                listOf(
                    Field.Image("$INCALL/$DRAWABLES/incall_bg.png", "Background picture", 1080, 2400),
                    Field.Color(INCALL, "incall_text_color", "Text"),
                ),
            ),
            FieldGroup(
                "Power menu",
                listOf(
                    Field.Color(SYSTEMUI, "power_menu_bg_color", "Background"),
                    Field.Image(sysui("power_menu_bg"), "Background picture", 1080, 2400),
                    Field.Image(sysui("power_off_icon"), "Power off icon", 192, 192),
                    Field.Image(sysui("power_reboot_icon"), "Restart icon", 192, 192),
                ),
            ),
            FieldGroup(
                "App backgrounds",
                listOf(
                    Field.Color(MIUI, "window_background_light", "Apps, light"),
                    Field.Color(MIUI, "window_background_dark", "Apps, dark"),
                    Field.Color(SETTINGS, "window_background", "Settings"),
                    Field.Image("$SETTINGS/$DRAWABLES/settings_bg.png", "Settings background picture", 1080, 2400),
                ),
            ),
        ),
        darkMode = true,
    )

    val hidden = Section(
        "hide", "Hide system UI", "Remove icons and elements by replacing them with transparent pictures",
        listOf(
            FieldGroup(
                "Status bar icons",
                listOf(
                    Field.Hide(sysui("stat_sys_alarm"), "Alarm"),
                    Field.Hide(sysui("stat_sys_data_bluetooth"), "Bluetooth"),
                    Field.Hide(sysui("stat_sys_nfc"), "NFC"),
                    Field.Hide(sysui("stat_sys_ringer_vibrate"), "Vibrate"),
                    Field.Hide(sysui("stat_sys_ringer_silent"), "Silent"),
                    Field.Hide(sysui("stat_sys_headset"), "Headphones"),
                    Field.Hide(sysui("stat_sys_location"), "Location"),
                    Field.Hide(sysui("stat_sys_vpn_ic"), "VPN"),
                    Field.Hide(sysui("stat_sys_data_fully_connected_volte"), "VoLTE"),
                    Field.Hide(sysui("stat_sys_signal_hd"), "HD calling"),
                ),
            ),
            FieldGroup(
                "Elements",
                listOf(
                    Field.Bool(SYSTEMUI, "config_show_carrier", "Show carrier name", true),
                    Field.Bool(SYSTEMUI, "config_show_network_speed", "Show network speed", true),
                    Field.Bool(SYSTEMUI, "config_show_battery_percent", "Show battery percentage", true),
                    Field.Hide("$HOME/$DRAWABLES/home_indicator.png", "Home screen page dots"),
                    Field.Hide(sysui("navigation_handle"), "Gesture handle"),
                ),
            ),
        ),
    )

    val wallpapers = Section(
        "wallpaper", "Wallpapers", "Home and lock screen wallpapers",
        listOf(
            FieldGroup(
                "Wallpapers",
                listOf(
                    Field.Image(WALLPAPER, "Home screen", 1080, 2400),
                    Field.Image(LOCK_WALLPAPER, "Lock screen", 1080, 2400),
                ),
            ),
        ),
    )

    /** The data-driven sections, by [Section.key]. */
    val sections = listOf(wallpapers, statusBar, launcher, fingerprint, sounds, otherApps, hidden).associateBy { it.key }

    /** Palette roles and the theme values each one feeds when applied to the whole theme. */
    enum class Role(val label: String) { Primary("Primary"), Secondary("Secondary"), Accent("Accent"), Background("Background"), Text("Text") }

    val roleTargets: Map<Role, List<Pair<String, String>>> = mapOf(
        Role.Primary to listOf(
            SYSTEMUI to "qs_tile_bg_active_color", SYSTEMUI to "miui_volume_progress_color",
            SYSTEMUI to "qs_brightness_slider_color", MIUI to "primary_color", FRAMEWORK to "accent_device_default",
        ),
        Role.Secondary to listOf(SYSTEMUI to "qs_tile_bg_color", MMS to "bubble_out_color", MIUI to "secondary_color"),
        Role.Accent to listOf(SYSTEMUI to "status_bar_clock_color", MIUI to "accent_color", HOME to "search_bar_bg_color"),
        Role.Background to listOf(
            SYSTEMUI to "notification_panel_bg_color", SYSTEMUI to "qs_background_color", SYSTEMUI to "miui_volume_bg_color",
            HOME to "folder_background_color", MIUI to "window_background_light",
        ),
        Role.Text to listOf(
            SYSTEMUI to "notification_title_color", SYSTEMUI to "notification_text_color",
            SYSTEMUI to "qs_tile_icon_color", HOME to "icon_title_text", HOME to "folder_title_color",
        ),
    )

    /** Every name the editors know, per component: the resource catalogue. */
    data class Entry(val component: String, val kind: String, val name: String, val label: String)

    val entries: List<Entry> by lazy {
        val out = ArrayList<Entry>()
        for (s in sections.values) for (g in s.groups) for (f in g.fields) {
            when (f) {
                is Field.Color -> out += Entry(f.component, "color", f.name, "${s.title} · ${g.title} · ${f.label}")
                is Field.Dimen -> out += Entry(f.component, "dimen", f.name, "${s.title} · ${g.title} · ${f.label}")
                is Field.Bool -> out += Entry(f.component, "bool", f.name, "${s.title} · ${g.title} · ${f.label}")
                is Field.Image -> out += Entry(f.path.substringBefore('/'), "file", f.path, "${s.title} · ${f.label}")
                is Field.Hide -> out += Entry(f.path.substringBefore('/'), "file", f.path, "${s.title} · hide ${f.label}")
                is Field.Sound -> out += Entry(f.path.substringBefore('/'), "file", f.path + ".mp3", "${s.title} · ${f.label}")
                is Field.File -> out += Entry(f.path.substringBefore('/'), "file", f.path, "${s.title} · ${f.label}")
            }
        }
        for ((role, targets) in roleTargets) for ((c, n) in targets) {
            if (out.none { it.component == c && it.name == n }) out += Entry(c, "color", n, "Palette · ${role.label}")
        }
        out += Entry(ICONS, "file", "$ICON_DIR/icon_background.png", "Icons · background for apps without an icon")
        out += Entry(ICONS, "file", "$ICON_DIR/icon_mask.png", "Icons · mask for apps without an icon")
        out += Entry(ICONS, "file", "$ICON_DIR/icon_border.png", "Icons · overlay for apps without an icon")
        out += Entry(ICONS, "file", "$ICON_DIR/icon_pattern.png", "Icons · pattern for apps without an icon")
        out += Entry(ICONS, "file", "$ICON_DIR/<package>.png", "Icons · one app's icon")
        out += Entry(ICONS, "file", "icons/fancy_icons/<package>/manifest.xml", "Icons · dynamic icon (MAML)")
        out += Entry("lockscreen", "file", LockscreenSpec.MANIFEST, "Lock screen · MAML layout")
        out += Entry("com.miui.aod", "file", AodSpec.MANIFEST, "Always-on display · MAML layout")
        out += Entry("clock_2x4", "file", "clock_2x4/manifest.xml", "Launcher · 2×4 clock widget (MAML)")
        out += Entry("clock_2x2", "file", "clock_2x2/manifest.xml", "Launcher · 2×2 clock widget (MAML)")
        out += Entry("fonts", "file", "fonts/Roboto-Regular.ttf", "Fonts · system font (MIUI 11 and older)")
        out += Entry("fonts", "file", "fonts/MiLanProVF.ttf", "Fonts · system font (MIUI 12–14)")
        out += Entry("fonts", "file", "fonts/MiSansVF.ttf", "Fonts · system font (HyperOS)")
        out += Entry("preview", "file", "preview/preview_launcher_0.jpg", "Store preview · home screen")
        out += Entry("preview", "file", "preview/preview_lockscreen_0.jpg", "Store preview · lock screen")
        out += Entry("preview", "file", "preview/preview_icons_0.jpg", "Store preview · icons")
        out.sortedWith(compareBy({ it.component }, { it.name }))
    }

    /** A readable name for a component folder. */
    fun componentLabel(part: String): String = when {
        part.startsWith("clock_") -> "Clock widget ${part.removePrefix("clock_")}"
        part == "com.miui.aod" -> "Always-on display"
        part == INCALL -> "Call screen"
        part == "description.xml" -> "Details"
        // The editor shows these side by side, so tell apart what the Apply tab groups together.
        part == "framework-res" -> "Android system"
        part == "framework-miui-res" || part == "miui" -> "MIUI system"
        part == "ringtones" -> "Ringtones"
        part == "audio" -> "System sounds"
        else -> dev.mtzapplier.MtzFile.partLabel(part)
    }
}
