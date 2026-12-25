package com.tvos.launcher;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Compact zero-dependency localization table for OnyxTV.
 * Lazily builds only the active locale (+ English fallback) to keep startup fast and heap tiny.
 */
public final class OnyxStrings {

    public static final String LANG_EN = "en";
    public static final String LANG_RO = "ro";
    public static final String LANG_DE = "de";
    public static final String LANG_ES = "es";
    public static final String LANG_FR = "fr";
    public static final String LANG_IT = "it";

    public static final String[] FORCE_STOP_LABELS = {
        "Force stop",
        "Oprire forțată",
        "Oprire fortata",
        "Stopp erzwingen",
        "Beenden erzwingen",
        "Forzar detención",
        "Forzar cierre",
        "Forcer l'arrêt",
        "Forcer l’arrêt",
        "Interruzione forzata",
        "Termina",
        "Forçar parada"
    };

    public static final String[] OK_LABELS = {
        "OK",
        "Acceptă",
        "Confirmă",
        "Aceptar",
        "Valider",
        "Conferma",
        "Ja"
    };

    public static final String[] YES_LABELS = {
        "Yes",
        "OK",
        "Da",
        "Ja",
        "Sí",
        "Si",
        "Oui",
        "Sì",
        "Confirm",
        "Confirmă",
        "Aceptar",
        "Valider",
        "Conferma"
    };

    public static final String[] REMOTES_ACCESSORIES_LABELS = {
        "Remotes & Accessories",
        "Remotes & accessories",
        "Remotes and Accessories",
        "Remotes and accessories",
        "Telecomenzi și accesorii",
        "Telecomenzi și Accesorii",
        "Fernbedienungen & Zubehör",
        "Fernbedienungen und Zubehör",
        "Mandos y accesorios",
        "Controles remotos y accesorios",
        "Télécommandes et accessoires",
        "Telecomandi e accessori"
    };

    public static final String[] BT_DISCONNECT_LABELS = {
        "Disconnect",
        "Deconectează",
        "Deconectare",
        "Trennen",
        "Verbindung trennen",
        "Desconectar",
        "Déconnecter",
        "Disconnetti"
    };

    private static final Map<String, Map<String, String>> TABLES = new HashMap<>(2);

    private OnyxStrings() {}

    public static boolean isSupported(String lang) {
        if (lang == null) return false;
        switch (lang) {
            case LANG_EN:
            case LANG_RO:
            case LANG_DE:
            case LANG_ES:
            case LANG_FR:
            case LANG_IT:
                return true;
            default:
                return false;
        }
    }

    public static Locale getLocale(String lang) {
        if (lang == null) return Locale.ENGLISH;
        switch (lang) {
            case LANG_RO: return new Locale("ro", "RO");
            case LANG_DE: return Locale.GERMAN;
            case LANG_ES: return Locale.forLanguageTag("es");
            case LANG_FR: return Locale.FRENCH;
            case LANG_IT: return Locale.ITALIAN;
            default: return Locale.ENGLISH;
        }
    }

    private static synchronized Map<String, String> getTable(String lang) {
        if (lang == null) return null;
        Map<String, String> existing = TABLES.get(lang);
        if (existing != null) return existing;

        Map<String, String> built;
        switch (lang) {
            case LANG_EN: built = buildEn(); break;
            case LANG_RO: built = buildRo(); break;
            case LANG_DE: built = buildDe(); break;
            case LANG_ES: built = buildEs(); break;
            case LANG_FR: built = buildFr(); break;
            case LANG_IT: built = buildIt(); break;
            default: return null;
        }
        TABLES.put(lang, built);
        return built;
    }

    public static String get(String lang, String key) {
        Map<String, String> table = getTable(lang);
        if (table != null) {
            String v = table.get(key);
            if (v != null) return v;
        }
        if (!LANG_EN.equals(lang)) {
            Map<String, String> fallback = getTable(LANG_EN);
            if (fallback != null) {
                String v = fallback.get(key);
                if (v != null) return v;
            }
        }
        return key;
    }

    public static String fmt(String lang, String key, Object... args) {
        try {
            return String.format(getLocale(lang), get(lang, key), args);
        } catch (Exception e) {
            return get(lang, key);
        }
    }

    public static String getAppSubtitle(String lang, String pkg) {
        if (pkg == null) return get(lang, "app_default_sub");
        switch (pkg) {
            case "org.jellyfin.androidtv":
            case "org.moonfin.androidtv": return get(lang, "sub_jellyfin");
            case "com.google.android.youtube.tv": return get(lang, "sub_youtube");
            case "com.liskovsoft.smarttubetv.beta":
            case "com.teamsmart.videomanager.tv": return get(lang, "sub_smarttube");
            case "com.netflix.ninja": return get(lang, "sub_netflix");
            case "tv.twitch.android.app": return get(lang, "sub_twitch");
            case "com.plexapp.android": return get(lang, "sub_plex");
            case "com.spotify.tv.android": return get(lang, "sub_spotify");
            case "com.stremio.one": return get(lang, "sub_stremio");
            case "org.xbmc.kodi": return get(lang, "sub_kodi");
            case "com.disney.disneyplus": return get(lang, "sub_disney");
            case "com.amazon.amazonvideo.livingroom": return get(lang, "sub_prime");
            case "org.videolan.vlc": return get(lang, "sub_vlc");
            case "com.apple.atve.androidtv.appletv": return get(lang, "sub_appletv");
            case "com.wbd.stream":
            case "com.hbo.hbonow": return get(lang, "sub_max");
            case "tv.emby.embyatv": return get(lang, "sub_emby");
            case "com.limelight":
            case "com.limelight.noir": return get(lang, "sub_moonlight");
            case "ar.tvplayer.tv": return get(lang, "sub_tivimate");
            case "com.crunchyroll.crunchyroid": return get(lang, "sub_crunchyroll");
            case "com.android.vending": return get(lang, "sub_playstore");
            case "com.android.tv.settings": return get(lang, "sub_settings");
            default: return get(lang, "app_default_sub");
        }
    }

    private static Map<String, String> buildEn() {
        Map<String, String> en = new HashMap<>(150);
        en.put("metric_ram", "RAM");
        en.put("metric_disk", "DISK");
        en.put("spot_boost_title", "Refresh Performance");
        en.put("spot_bt_title", "Remotes & Accessories");
        en.put("spot_bt_sub", "Pair & manage Bluetooth devices");
        en.put("spot_wifi_title", "Network & Internet");
        en.put("spot_wifi_sub", "Wi-Fi & connection settings");
        en.put("spot_settings_title", "OnyxTV Settings");
        en.put("spot_settings_sub", "OnyxTV v%s • Clock, remote & updates");
        en.put("spot_settings_update", "OnyxTV %s is ready to install");
        en.put("spot_remote_sub", "Customize hardware remote buttons");
        en.put("spot_hidden_sub", "Restore apps hidden from your dock");
        en.put("spot_protected_badge", "Protected");
        en.put("dock_all_hidden_title", "All Apps Hidden");
        en.put("dock_all_hidden_sub", "Open OnyxTV Settings to restore hidden apps");
        en.put("bt_title", "Bluetooth");
        en.put("bt_checking", "Checking devices…");
        en.put("bt_off", "Bluetooth is off");
        en.put("bt_off_hint", "Turn on Bluetooth in Remotes & Accessories.");
        en.put("bt_summary", "%d connected  •  %d paired");
        en.put("bt_empty", "No paired devices yet.");
        en.put("bt_connected", "Connected");
        en.put("bt_saved", "Saved");
        en.put("bt_disconnect", "Disconnect");
        en.put("bt_disconnecting", "Disconnecting…");
        en.put("bt_disconnected", "Disconnected %s");
        en.put("bt_disconnect_failed", "Could not disconnect %s");
        en.put("bt_action", "Remotes & Accessories");
        en.put("wifi_title", "Network & Internet");
        en.put("wifi_checking", "Checking connection…");
        en.put("wifi_connected", "Connected");
        en.put("wifi_offline", "Offline");
        en.put("wifi_not_connected", "Not connected");
        en.put("wifi_row_network", "Network");
        en.put("wifi_row_ip", "IP Address");
        en.put("wifi_row_signal", "Signal");
        en.put("wifi_row_speed", "Link Speed");
        en.put("wifi_ethernet", "Ethernet");
        en.put("wifi_wired", "Wired");
        en.put("wifi_excellent", "Excellent");
        en.put("wifi_good", "Good");
        en.put("wifi_fair", "Fair");
        en.put("wifi_weak", "Weak");
        en.put("wifi_action", "Network Settings");
        en.put("set_title", "OnyxTV Settings");
        en.put("set_clock", "Clock Format");
        en.put("set_clock_24", "24-hour");
        en.put("set_clock_12", "12-hour");
        en.put("set_hidden", "Hidden Apps");
        en.put("set_hidden_none", "None");
        en.put("set_hidden_count", "%d hidden ›");
        en.put("set_hidden_empty", "No hidden apps.\nLong-press any app on the home screen to hide it.");
        en.put("set_hidden_unhide", "Show");
        en.put("set_hidden_restore_all", "Restore All");
        en.put("set_hidden_restored", "Restored hidden apps");
        en.put("set_remote", "Remote Shortcuts");
        en.put("set_remote_count", "%d mapped ›");
        en.put("set_remote_add", "+ Remap a Remote Button");
        en.put("set_remote_press", "Press any remote button… (Back to cancel)");
        en.put("set_remote_hint", "◀ ▶ or OK to change  •  Hold OK to remove");
        en.put("set_remote_empty", "No remapped buttons yet.");
        en.put("set_service_off", "Remote Service Off");
        en.put("set_service_fix", "Enable ›");
        en.put("set_override_home", "Override Home Button");
        en.put("set_on", "On");
        en.put("set_off", "Off");
        en.put("set_tv_setup", "TV Setup");
        en.put("spot_setup_sub", "Enable permissions directly on your TV");
        en.put("setup_intro", "Enable these on your TV for full no-PC functionality:");
        en.put("setup_all_done", "✓ Ready");
        en.put("setup_remaining", "%d left ›");
        en.put("setup_done", "✓ Ready");
        en.put("setup_enable", "Enable ›");
        en.put("setup_allow", "Allow ›");
        en.put("setup_item_service", "Remote & Home Service");
        en.put("setup_item_bt", "Bluetooth Devices");
        en.put("setup_item_wifi", "Wi-Fi Network Name");
        en.put("setup_item_ota", "App Updates (OTA)");
        en.put("perm_bt_needed", "Permission needed to list devices");
        en.put("perm_grant_bt", "Allow Bluetooth Devices");
        en.put("perm_grant_wifi", "Show Wi-Fi Name (Allow Location)");
        en.put("set_back", "← Back");
        en.put("sub_jellyfin", "Personal Media Server");
        en.put("sub_youtube", "Watch & Stream");
        en.put("sub_smarttube", "Ad-Free YouTube");
        en.put("sub_netflix", "Movies & Series");
        en.put("sub_twitch", "Live Streaming");
        en.put("sub_plex", "Media Server");
        en.put("sub_spotify", "Music & Podcasts");
        en.put("sub_stremio", "Video Streaming");
        en.put("sub_kodi", "Media Center");
        en.put("sub_disney", "Movies & Originals");
        en.put("sub_prime", "Prime Video");
        en.put("sub_vlc", "Media Player");
        en.put("sub_appletv", "Originals & Cinema");
        en.put("sub_max", "Movies & Series");
        en.put("sub_emby", "Media Server");
        en.put("sub_moonlight", "PC Game Streaming");
        en.put("sub_tivimate", "Live TV & IPTV");
        en.put("sub_crunchyroll", "Anime Streaming");
        en.put("sub_playstore", "Apps & Updates");
        en.put("sub_settings", "System Preferences");
        en.put("upd_title", "Software Update");
        en.put("upd_avail", "Update Available");
        en.put("upd_ver_new", "Installed v%s  →  New %s");
        en.put("upd_ver_cur", "Installed v%s  •  Up to date");
        en.put("upd_checking", "Checking GitHub for the latest release…");
        en.put("upd_btn_checking", "Checking…");
        en.put("upd_latest", "You're running the latest version of OnyxTV.");
        en.put("upd_btn_check", "Check for Updates");
        en.put("upd_btn_now", "Update Now");
        en.put("upd_downloading", "Downloading %s…");
        en.put("upd_downloading_pct", "Downloading… %d%%");
        en.put("upd_btn_downloading", "Downloading…");
        en.put("upd_opening_installer", "Opening installer…");
        en.put("upd_btn_installing", "Installing…");
        en.put("upd_updated", "OnyxTV updated");
        en.put("upd_cancelled", "Update cancelled");
        en.put("upd_failed", "Installation failed");
        en.put("upd_no_installer", "Unable to open installer");
        en.put("app_default_sub", "Application");
        en.put("menu_open", "Open App");
        en.put("menu_rearrange", "Rearrange Apps");
        en.put("rearrange_title", "Rearrange Apps");
        en.put("rearrange_pick", "Press OK to grab an app • Back when done");
        en.put("rearrange_move", "Move with ◀ ▶ • Press OK to drop");
        en.put("menu_force_stop", "Force Stop");
        en.put("menu_hide", "Hide App");
        en.put("menu_info", "App Info");
        en.put("menu_protect", "Protect from Refresh");
        en.put("menu_unprotect", "Allow in Refresh");
        en.put("menu_uninstall", "Uninstall App");
        en.put("toast_protected", "%s protected from Refresh");
        en.put("toast_unprotected", "%s included in Refresh");
        en.put("remote_action_refresh", "Refresh Performance");
        en.put("toast_hidden", "%s hidden • Restore in OnyxTV Settings");
        en.put("toast_cannot_launch", "Cannot launch %s");
        en.put("toast_not_installed", "%s is not installed yet");
        en.put("toast_cleared_mb", "Processes cleared • Freed %d MB");
        en.put("toast_cleared", "Background processes cleared");
        en.put("ov_title", "Refreshing Performance");
        en.put("ov_title_single", "Stopping App");
        en.put("ov_clearing", "Clearing background memory…");
        en.put("ov_stopping", "Stopping %s…");
        en.put("ov_done_both_one", "Force stopped 1 app • Freed %d MB");
        en.put("ov_done_both_many", "Force stopped %d apps • Freed %d MB");
        en.put("ov_done_one", "Force stopped 1 app");
        en.put("ov_done_many", "Force stopped %d apps");
        en.put("ov_done_all", "All apps stopped • Performance refreshed");
        en.put("ov_single_done", "Force stopped %s");
        return en;
    }

    private static Map<String, String> buildRo() {
        Map<String, String> ro = new HashMap<>(150);
        ro.put("metric_ram", "RAM");
        ro.put("metric_disk", "DISC");
        ro.put("spot_boost_title", "Curățare Performanță");
        ro.put("spot_bt_title", "Telecomenzi și Accesorii");
        ro.put("spot_bt_sub", "Asociază și gestionează dispozitive Bluetooth");
        ro.put("spot_wifi_title", "Rețea și Internet");
        ro.put("spot_wifi_sub", "Setări Wi-Fi și conexiune");
        ro.put("spot_settings_title", "Setări OnyxTV");
        ro.put("spot_settings_sub", "OnyxTV v%s • Ceas, telecomandă și actualizări");
        ro.put("spot_settings_update", "OnyxTV %s este gata de instalare");
        ro.put("spot_remote_sub", "Personalizează butoanele telecomenzii");
        ro.put("spot_hidden_sub", "Restaurează aplicațiile ascunse");
        ro.put("spot_protected_badge", "Protejată");
        ro.put("dock_all_hidden_title", "Toate aplicațiile sunt ascunse");
        ro.put("dock_all_hidden_sub", "Deschide Setări OnyxTV pentru a le restaura");
        ro.put("bt_title", "Bluetooth");
        ro.put("bt_checking", "Se verifică dispozitivele…");
        ro.put("bt_off", "Bluetooth este oprit");
        ro.put("bt_off_hint", "Pornește Bluetooth din Telecomenzi și Accesorii.");
        ro.put("bt_summary", "%d conectate  •  %d asociate");
        ro.put("bt_empty", "Niciun dispozitiv asociat.");
        ro.put("bt_connected", "Conectat");
        ro.put("bt_saved", "Salvat");
        ro.put("bt_disconnect", "Deconectează");
        ro.put("bt_disconnecting", "Se deconectează…");
        ro.put("bt_disconnected", "%s deconectat");
        ro.put("bt_disconnect_failed", "Nu s-a putut deconecta %s");
        ro.put("bt_action", "Telecomenzi și Accesorii");
        ro.put("wifi_title", "Rețea și Internet");
        ro.put("wifi_checking", "Se verifică conexiunea…");
        ro.put("wifi_connected", "Conectat");
        ro.put("wifi_offline", "Deconectat");
        ro.put("wifi_not_connected", "Neconectat");
        ro.put("wifi_row_network", "Rețea");
        ro.put("wifi_row_ip", "Adresă IP");
        ro.put("wifi_row_signal", "Semnal");
        ro.put("wifi_row_speed", "Viteză");
        ro.put("wifi_ethernet", "Ethernet");
        ro.put("wifi_wired", "Cablu");
        ro.put("wifi_excellent", "Excelent");
        ro.put("wifi_good", "Bun");
        ro.put("wifi_fair", "Mediu");
        ro.put("wifi_weak", "Slab");
        ro.put("wifi_action", "Setări Rețea");
        ro.put("set_title", "Setări OnyxTV");
        ro.put("set_clock", "Format Ceas");
        ro.put("set_clock_24", "24 ore");
        ro.put("set_clock_12", "12 ore");
        ro.put("set_hidden", "Aplicații Ascunse");
        ro.put("set_hidden_none", "Niciuna");
        ro.put("set_hidden_count", "%d ascunse ›");
        ro.put("set_hidden_empty", "Nicio aplicație ascunsă.\nȚine apăsat pe orice aplicație pentru a o ascunde.");
        ro.put("set_hidden_unhide", "Afișează");
        ro.put("set_hidden_restore_all", "Restaurează Tot");
        ro.put("set_hidden_restored", "Aplicațiile ascunse au fost afișate");
        ro.put("set_remote", "Butoane Telecomandă");
        ro.put("set_remote_count", "%d mapate ›");
        ro.put("set_remote_add", "+ Mapează un Buton");
        ro.put("set_remote_press", "Apasă orice buton de pe telecomandă… (Înapoi pt. anulare)");
        ro.put("set_remote_hint", "◀ ▶ sau OK pt. schimbare  •  Ține OK pt. ștergere");
        ro.put("set_remote_empty", "Niciun buton mapat.");
        ro.put("set_service_off", "Serviciu Telecomandă Oprit");
        ro.put("set_service_fix", "Activează ›");
        ro.put("set_override_home", "Preia Butonul Acasă");
        ro.put("set_on", "Pornit");
        ro.put("set_off", "Oprit");
        ro.put("set_tv_setup", "Configurare TV");
        ro.put("spot_setup_sub", "Activează permisiunile direct pe TV");
        ro.put("setup_intro", "Activează-le direct pe TV pentru funcționare completă fără PC:");
        ro.put("setup_all_done", "✓ Gata");
        ro.put("setup_remaining", "%d rămase ›");
        ro.put("setup_done", "✓ Gata");
        ro.put("setup_enable", "Activează ›");
        ro.put("setup_allow", "Permite ›");
        ro.put("setup_item_service", "Serviciu Telecomandă & Acasă");
        ro.put("setup_item_bt", "Dispozitive Bluetooth");
        ro.put("setup_item_wifi", "Nume Rețea Wi-Fi");
        ro.put("setup_item_ota", "Actualizări Aplicație (OTA)");
        ro.put("perm_bt_needed", "Permisiune necesară pt. dispozitive");
        ro.put("perm_grant_bt", "Permite Dispozitive Bluetooth");
        ro.put("perm_grant_wifi", "Arată Numele Wi-Fi (Permite Locația)");
        ro.put("set_back", "← Înapoi");
        ro.put("sub_jellyfin", "Server Media Personal");
        ro.put("sub_youtube", "Video și Streaming");
        ro.put("sub_smarttube", "YouTube fără reclame");
        ro.put("sub_netflix", "Filme și Seriale");
        ro.put("sub_twitch", "Streaming Live");
        ro.put("sub_plex", "Server Media");
        ro.put("sub_spotify", "Muzică și Podcasturi");
        ro.put("sub_stremio", "Streaming Video");
        ro.put("sub_kodi", "Centru Media");
        ro.put("sub_disney", "Filme și Originale");
        ro.put("sub_prime", "Prime Video");
        ro.put("sub_vlc", "Player Media");
        ro.put("sub_appletv", "Originale și Cinema");
        ro.put("sub_max", "Filme și Seriale");
        ro.put("sub_emby", "Server Media");
        ro.put("sub_moonlight", "Streaming Jocuri PC");
        ro.put("sub_tivimate", "TV Live și IPTV");
        ro.put("sub_crunchyroll", "Streaming Anime");
        ro.put("sub_playstore", "Aplicații și Actualizări");
        ro.put("sub_settings", "Preferințe Sistem");
        ro.put("upd_title", "Actualizare Software");
        ro.put("upd_avail", "Actualizare Disponibilă");
        ro.put("upd_ver_new", "Instalat v%s  →  Nou %s");
        ro.put("upd_ver_cur", "Instalat v%s  •  La zi");
        ro.put("upd_checking", "Se verifică pe GitHub ultima versiune…");
        ro.put("upd_btn_checking", "Se verifică…");
        ro.put("upd_latest", "Rulezi cea mai nouă versiune OnyxTV.");
        ro.put("upd_btn_check", "Caută Actualizări");
        ro.put("upd_btn_now", "Actualizează Acum");
        ro.put("upd_downloading", "Se descarcă %s…");
        ro.put("upd_downloading_pct", "Se descarcă… %d%%");
        ro.put("upd_btn_downloading", "Se descarcă…");
        ro.put("upd_opening_installer", "Se deschide instalatorul…");
        ro.put("upd_btn_installing", "Se instalează…");
        ro.put("upd_updated", "OnyxTV actualizat");
        ro.put("upd_cancelled", "Actualizare anulată");
        ro.put("upd_failed", "Instalarea a eșuat");
        ro.put("upd_no_installer", "Nu se poate deschide instalatorul");
        ro.put("app_default_sub", "Aplicație");
        ro.put("menu_open", "Deschide");
        ro.put("menu_rearrange", "Rearanjează Aplicații");
        ro.put("rearrange_title", "Rearanjează Aplicații");
        ro.put("rearrange_pick", "Apasă OK pentru a prinde • Înapoi când termini");
        ro.put("rearrange_move", "Mută cu ◀ ▶ • Apasă OK pentru a fixa");
        ro.put("menu_force_stop", "Oprire Forțată");
        ro.put("menu_hide", "Ascunde Aplicația");
        ro.put("menu_info", "Informații Aplicație");
        ro.put("menu_protect", "Protejează la Curățare");
        ro.put("menu_unprotect", "Permite la Curățare");
        ro.put("menu_uninstall", "Dezinstalează");
        ro.put("toast_protected", "%s protejată la Curățare");
        ro.put("toast_unprotected", "%s inclusă la Curățare");
        ro.put("remote_action_refresh", "Curățare Performanță");
        ro.put("toast_hidden", "%s ascunsă • Restaurează din Setări OnyxTV");
        ro.put("toast_cannot_launch", "Nu se poate deschide %s");
        ro.put("toast_not_installed", "%s nu este instalată");
        ro.put("toast_cleared_mb", "Procese curățate • %d MB eliberați");
        ro.put("toast_cleared", "Procese de fundal curățate");
        ro.put("ov_title", "Curățare Performanță");
        ro.put("ov_title_single", "Oprire Aplicație");
        ro.put("ov_clearing", "Se eliberează memoria de fundal…");
        ro.put("ov_stopping", "Se oprește %s…");
        ro.put("ov_done_both_one", "1 aplicație oprită • %d MB eliberați");
        ro.put("ov_done_both_many", "%d aplicații oprite • %d MB eliberați");
        ro.put("ov_done_one", "1 aplicație oprită");
        ro.put("ov_done_many", "%d aplicații oprite");
        ro.put("ov_done_all", "Toate aplicațiile oprite • Performanță curățată");
        ro.put("ov_single_done", "%s a fost oprită");
        return ro;
    }

    private static Map<String, String> buildDe() {
        Map<String, String> de = new HashMap<>(150);
        de.put("metric_ram", "RAM");
        de.put("metric_disk", "DISK");
        de.put("spot_boost_title", "Leistung auffrischen");
        de.put("spot_bt_title", "Fernbedienungen & Zubehör");
        de.put("spot_bt_sub", "Bluetooth-Geräte koppeln & verwalten");
        de.put("spot_wifi_title", "Netzwerk & Internet");
        de.put("spot_wifi_sub", "WLAN- & Verbindungseinstellungen");
        de.put("spot_settings_title", "OnyxTV Einstellungen");
        de.put("spot_settings_sub", "OnyxTV v%s • Uhr, Fernbedienung & Updates");
        de.put("spot_settings_update", "OnyxTV %s ist zur Installation bereit");
        de.put("spot_remote_sub", "Fernbedienungstasten individuell belegen");
        de.put("spot_hidden_sub", "Ausgeblendete Apps wiederherstellen");
        de.put("spot_protected_badge", "Geschützt");
        de.put("dock_all_hidden_title", "Alle Apps ausgeblendet");
        de.put("dock_all_hidden_sub", "OnyxTV Einstellungen zum Wiederherstellen öffnen");
        de.put("bt_title", "Bluetooth");
        de.put("bt_checking", "Geräte werden geprüft…");
        de.put("bt_off", "Bluetooth ist aus");
        de.put("bt_off_hint", "Bluetooth unter Fernbedienungen & Zubehör aktivieren.");
        de.put("bt_summary", "%d verbunden  •  %d gekoppelt");
        de.put("bt_empty", "Noch keine gekoppelten Geräte.");
        de.put("bt_connected", "Verbunden");
        de.put("bt_saved", "Gespeichert");
        de.put("bt_disconnect", "Trennen");
        de.put("bt_disconnecting", "Wird getrennt…");
        de.put("bt_disconnected", "%s getrennt");
        de.put("bt_disconnect_failed", "%s konnte nicht getrennt werden");
        de.put("bt_action", "Fernbedienungen & Zubehör");
        de.put("wifi_title", "Netzwerk & Internet");
        de.put("wifi_checking", "Verbindung wird geprüft…");
        de.put("wifi_connected", "Verbunden");
        de.put("wifi_offline", "Offline");
        de.put("wifi_not_connected", "Nicht verbunden");
        de.put("wifi_row_network", "Netzwerk");
        de.put("wifi_row_ip", "IP-Adresse");
        de.put("wifi_row_signal", "Signal");
        de.put("wifi_row_speed", "Link-Tempo");
        de.put("wifi_ethernet", "Ethernet");
        de.put("wifi_wired", "Kabel");
        de.put("wifi_excellent", "Ausgezeichnet");
        de.put("wifi_good", "Gut");
        de.put("wifi_fair", "Mittel");
        de.put("wifi_weak", "Schwach");
        de.put("wifi_action", "Netzwerkeinstellungen");
        de.put("set_title", "OnyxTV Einstellungen");
        de.put("set_clock", "Uhrzeitformat");
        de.put("set_clock_24", "24 Stunden");
        de.put("set_clock_12", "12 Stunden");
        de.put("set_hidden", "Ausgeblendete Apps");
        de.put("set_hidden_none", "Keine");
        de.put("set_hidden_count", "%d ausgeblendet ›");
        de.put("set_hidden_empty", "Keine ausgeblendeten Apps.\nLange auf eine App drücken zum Ausblenden.");
        de.put("set_hidden_unhide", "Anzeigen");
        de.put("set_hidden_restore_all", "Alle wiederherstellen");
        de.put("set_hidden_restored", "Ausgeblendete Apps wiederhergestellt");
        de.put("set_remote", "Fernbedienungstasten");
        de.put("set_remote_count", "%d belegt ›");
        de.put("set_remote_add", "+ Taste neu belegen");
        de.put("set_remote_press", "Beliebige Taste drücken… (Zurück zum Abbrechen)");
        de.put("set_remote_hint", "◀ ▶ oder OK ändern  •  OK halten zum Entfernen");
        de.put("set_remote_empty", "Noch keine Tasten belegt.");
        de.put("set_service_off", "Fernbedienungsdienst aus");
        de.put("set_service_fix", "Aktivieren ›");
        de.put("set_override_home", "Home-Taste übernehmen");
        de.put("set_on", "Ein");
        de.put("set_off", "Aus");
        de.put("set_tv_setup", "TV-Einrichtung");
        de.put("spot_setup_sub", "Berechtigungen direkt auf dem TV aktivieren");
        de.put("setup_intro", "Direkt auf dem TV aktivieren für volle Funktion ohne PC:");
        de.put("setup_all_done", "✓ Bereit");
        de.put("setup_remaining", "%d offen ›");
        de.put("setup_done", "✓ Bereit");
        de.put("setup_enable", "Aktivieren ›");
        de.put("setup_allow", "Erlauben ›");
        de.put("setup_item_service", "Fernbedienung & Home-Dienst");
        de.put("setup_item_bt", "Bluetooth-Geräte");
        de.put("setup_item_wifi", "WLAN-Netzwerkname");
        de.put("setup_item_ota", "App-Updates (OTA)");
        de.put("perm_bt_needed", "Berechtigung für Geräteliste nötig");
        de.put("perm_grant_bt", "Bluetooth-Geräte erlauben");
        de.put("perm_grant_wifi", "WLAN-Name anzeigen (Standort)");
        de.put("set_back", "← Zurück");
        de.put("sub_jellyfin", "Persönlicher Medienserver");
        de.put("sub_youtube", "Videos & Streaming");
        de.put("sub_smarttube", "Werbefreies YouTube");
        de.put("sub_netflix", "Filme & Serien");
        de.put("sub_twitch", "Live-Streaming");
        de.put("sub_plex", "Medienserver");
        de.put("sub_spotify", "Musik & Podcasts");
        de.put("sub_stremio", "Video-Streaming");
        de.put("sub_kodi", "Mediencenter");
        de.put("sub_disney", "Filme & Originale");
        de.put("sub_prime", "Prime Video");
        de.put("sub_vlc", "Medienplayer");
        de.put("sub_appletv", "Originale & Kino");
        de.put("sub_max", "Filme & Serien");
        de.put("sub_emby", "Medienserver");
        de.put("sub_moonlight", "PC-Game-Streaming");
        de.put("sub_tivimate", "Live-TV & IPTV");
        de.put("sub_crunchyroll", "Anime-Streaming");
        de.put("sub_playstore", "Apps & Updates");
        de.put("sub_settings", "Systemeinstellungen");
        de.put("upd_title", "Software-Update");
        de.put("upd_avail", "Update verfügbar");
        de.put("upd_ver_new", "Installiert v%s  →  Neu %s");
        de.put("upd_ver_cur", "Installiert v%s  •  Aktuell");
        de.put("upd_checking", "Suche auf GitHub nach der neuesten Version…");
        de.put("upd_btn_checking", "Wird geprüft…");
        de.put("upd_latest", "Du nutzt die neueste Version von OnyxTV.");
        de.put("upd_btn_check", "Nach Updates suchen");
        de.put("upd_btn_now", "Jetzt aktualisieren");
        de.put("upd_downloading", "Lade %s herunter…");
        de.put("upd_downloading_pct", "Wird geladen… %d%%");
        de.put("upd_btn_downloading", "Wird geladen…");
        de.put("upd_opening_installer", "Installer wird geöffnet…");
        de.put("upd_btn_installing", "Wird installiert…");
        de.put("upd_updated", "OnyxTV aktualisiert");
        de.put("upd_cancelled", "Update abgebrochen");
        de.put("upd_failed", "Installation fehlgeschlagen");
        de.put("upd_no_installer", "Installer konnte nicht geöffnet werden");
        de.put("app_default_sub", "App");
        de.put("menu_open", "App öffnen");
        de.put("menu_rearrange", "Apps anordnen");
        de.put("rearrange_title", "Apps anordnen");
        de.put("rearrange_pick", "OK zum Greifen • Zurück zum Beenden");
        de.put("rearrange_move", "Mit ◀ ▶ verschieben • OK zum Ablegen");
        de.put("menu_force_stop", "Stopp erzwingen");
        de.put("menu_hide", "App ausblenden");
        de.put("menu_info", "App-Info");
        de.put("menu_protect", "Vor Optimierung schützen");
        de.put("menu_unprotect", "Bei Optimierung stoppen");
        de.put("menu_uninstall", "Deinstallieren");
        de.put("toast_protected", "%s vor Optimierung geschützt");
        de.put("toast_unprotected", "%s wird wieder optimiert");
        de.put("remote_action_refresh", "Leistung optimieren");
        de.put("toast_hidden", "%s ausgeblendet • In OnyxTV Einstellungen wiederherstellen");
        de.put("toast_cannot_launch", "%s konnte nicht gestartet werden");
        de.put("toast_not_installed", "%s ist noch nicht installiert");
        de.put("toast_cleared_mb", "Prozesse geleert • %d MB frei");
        de.put("toast_cleared", "Hintergrundprozesse geleert");
        de.put("ov_title", "Leistung auffrischen");
        de.put("ov_title_single", "App wird beendet");
        de.put("ov_clearing", "Hintergrundspeicher wird geleert…");
        de.put("ov_stopping", "%s wird beendet…");
        de.put("ov_done_both_one", "1 App beendet • %d MB frei");
        de.put("ov_done_both_many", "%d Apps beendet • %d MB frei");
        de.put("ov_done_one", "1 App beendet");
        de.put("ov_done_many", "%d Apps beendet");
        de.put("ov_done_all", "Alle Apps beendet • Leistung aufgefrischt");
        de.put("ov_single_done", "%s beendet");
        return de;
    }

    private static Map<String, String> buildEs() {
        Map<String, String> es = new HashMap<>(150);
        es.put("metric_ram", "RAM");
        es.put("metric_disk", "DISCO");
        es.put("spot_boost_title", "Optimizar Rendimiento");
        es.put("spot_bt_title", "Mandos y Accesorios");
        es.put("spot_bt_sub", "Vincular y gestionar dispositivos Bluetooth");
        es.put("spot_wifi_title", "Red e Internet");
        es.put("spot_wifi_sub", "Ajustes de Wi-Fi y conexión");
        es.put("spot_settings_title", "Ajustes de OnyxTV");
        es.put("spot_settings_sub", "OnyxTV v%s • Reloj, mando y actualizaciones");
        es.put("spot_settings_update", "OnyxTV %s está listo para instalar");
        es.put("spot_remote_sub", "Personalizar botones del mando");
        es.put("spot_hidden_sub", "Restaurar apps ocultas del inicio");
        es.put("spot_protected_badge", "Protegida");
        es.put("dock_all_hidden_title", "Todas las apps ocultas");
        es.put("dock_all_hidden_sub", "Abre Ajustes de OnyxTV para restaurarlas");
        es.put("bt_title", "Bluetooth");
        es.put("bt_checking", "Comprobando dispositivos…");
        es.put("bt_off", "Bluetooth desactivado");
        es.put("bt_off_hint", "Activa Bluetooth en Mandos y Accesorios.");
        es.put("bt_summary", "%d conectados  •  %d vinculados");
        es.put("bt_empty", "Aún no hay dispositivos vinculados.");
        es.put("bt_connected", "Conectado");
        es.put("bt_saved", "Guardado");
        es.put("bt_disconnect", "Desconectar");
        es.put("bt_disconnecting", "Desconectando…");
        es.put("bt_disconnected", "%s desconectado");
        es.put("bt_disconnect_failed", "No se pudo desconectar %s");
        es.put("bt_action", "Mandos y Accesorios");
        es.put("wifi_title", "Red e Internet");
        es.put("wifi_checking", "Comprobando conexión…");
        es.put("wifi_connected", "Conectado");
        es.put("wifi_offline", "Sin conexión");
        es.put("wifi_not_connected", "No conectado");
        es.put("wifi_row_network", "Red");
        es.put("wifi_row_ip", "Dirección IP");
        es.put("wifi_row_signal", "Señal");
        es.put("wifi_row_speed", "Velocidad");
        es.put("wifi_ethernet", "Ethernet");
        es.put("wifi_wired", "Cable");
        es.put("wifi_excellent", "Excelente");
        es.put("wifi_good", "Buena");
        es.put("wifi_fair", "Regular");
        es.put("wifi_weak", "Débil");
        es.put("wifi_action", "Ajustes de Red");
        es.put("set_title", "Ajustes de OnyxTV");
        es.put("set_clock", "Formato de Reloj");
        es.put("set_clock_24", "24 horas");
        es.put("set_clock_12", "12 horas");
        es.put("set_hidden", "Apps Ocultas");
        es.put("set_hidden_none", "Ninguna");
        es.put("set_hidden_count", "%d ocultas ›");
        es.put("set_hidden_empty", "No hay apps ocultas.\nMantén pulsada una app en inicio para ocultarla.");
        es.put("set_hidden_unhide", "Mostrar");
        es.put("set_hidden_restore_all", "Restaurar Todas");
        es.put("set_hidden_restored", "Apps ocultas restauradas");
        es.put("set_remote", "Botones del Mando");
        es.put("set_remote_count", "%d asignados ›");
        es.put("set_remote_add", "+ Asignar Botón del Mando");
        es.put("set_remote_press", "Pulsa cualquier botón del mando… (Atrás para cancelar)");
        es.put("set_remote_hint", "◀ ▶ o OK cambiar  •  Mantén OK para quitar");
        es.put("set_remote_empty", "No hay botones asignados.");
        es.put("set_service_off", "Servicio del Mando Desactivado");
        es.put("set_service_fix", "Activar ›");
        es.put("set_override_home", "Reemplazar Botón Inicio");
        es.put("set_on", "Activado");
        es.put("set_off", "Desactivado");
        es.put("set_tv_setup", "Configuración TV");
        es.put("spot_setup_sub", "Activa los permisos directamente en tu TV");
        es.put("setup_intro", "Actívalos en tu TV para usar todo sin PC:");
        es.put("setup_all_done", "✓ Listo");
        es.put("setup_remaining", "%d pendientes ›");
        es.put("setup_done", "✓ Listo");
        es.put("setup_enable", "Activar ›");
        es.put("setup_allow", "Permitir ›");
        es.put("setup_item_service", "Servicio de Mando e Inicio");
        es.put("setup_item_bt", "Dispositivos Bluetooth");
        es.put("setup_item_wifi", "Nombre de Red Wi-Fi");
        es.put("setup_item_ota", "Actualizaciones (OTA)");
        es.put("perm_bt_needed", "Permiso necesario para listar dispositivos");
        es.put("perm_grant_bt", "Permitir Dispositivos Bluetooth");
        es.put("perm_grant_wifi", "Mostrar Nombre Wi-Fi (Ubicación)");
        es.put("set_back", "← Atrás");
        es.put("sub_jellyfin", "Servidor Multimedia");
        es.put("sub_youtube", "Ver y Transmitir");
        es.put("sub_smarttube", "YouTube sin anuncios");
        es.put("sub_netflix", "Películas y Series");
        es.put("sub_twitch", "Directos");
        es.put("sub_plex", "Servidor Multimedia");
        es.put("sub_spotify", "Música y Podcasts");
        es.put("sub_stremio", "Streaming de Vídeo");
        es.put("sub_kodi", "Centro Multimedia");
        es.put("sub_disney", "Películas y Originales");
        es.put("sub_prime", "Prime Video");
        es.put("sub_vlc", "Reproductor Multimedia");
        es.put("sub_appletv", "Originales y Cine");
        es.put("sub_max", "Películas y Series");
        es.put("sub_emby", "Servidor Multimedia");
        es.put("sub_moonlight", "Streaming de Juegos PC");
        es.put("sub_tivimate", "TV en Directo e IPTV");
        es.put("sub_crunchyroll", "Streaming de Anime");
        es.put("sub_playstore", "Apps y Actualizaciones");
        es.put("sub_settings", "Preferencias del Sistema");
        es.put("upd_title", "Actualización");
        es.put("upd_avail", "Actualización Disponible");
        es.put("upd_ver_new", "Instalada v%s  →  Nueva %s");
        es.put("upd_ver_cur", "Instalada v%s  •  Al día");
        es.put("upd_checking", "Buscando la última versión en GitHub…");
        es.put("upd_btn_checking", "Comprobando…");
        es.put("upd_latest", "Tienes la última versión de OnyxTV.");
        es.put("upd_btn_check", "Buscar Actualizaciones");
        es.put("upd_btn_now", "Actualizar Ahora");
        es.put("upd_downloading", "Descargando %s…");
        es.put("upd_downloading_pct", "Descargando… %d%%");
        es.put("upd_btn_downloading", "Descargando…");
        es.put("upd_opening_installer", "Abriendo instalador…");
        es.put("upd_btn_installing", "Instalando…");
        es.put("upd_updated", "OnyxTV actualizado");
        es.put("upd_cancelled", "Actualización cancelada");
        es.put("upd_failed", "Error en la instalación");
        es.put("upd_no_installer", "No se pudo abrir el instalador");
        es.put("app_default_sub", "Aplicación");
        es.put("menu_open", "Abrir App");
        es.put("menu_rearrange", "Reordenar Apps");
        es.put("rearrange_title", "Reordenar Apps");
        es.put("rearrange_pick", "Pulsa OK para mover una app • Atrás para salir");
        es.put("rearrange_move", "Mueve con ◀ ▶ • Pulsa OK para soltar");
        es.put("menu_force_stop", "Forzar Detención");
        es.put("menu_hide", "Ocultar App");
        es.put("menu_info", "Info de la App");
        es.put("menu_protect", "Proteger de Limpieza");
        es.put("menu_unprotect", "Permitir en Limpieza");
        es.put("menu_uninstall", "Desinstalar");
        es.put("toast_protected", "%s protegida de Limpieza");
        es.put("toast_unprotected", "%s incluida en Limpieza");
        es.put("remote_action_refresh", "Optimizar Rendimiento");
        es.put("toast_hidden", "%s oculta • Restaurar en Ajustes de OnyxTV");
        es.put("toast_cannot_launch", "No se puede abrir %s");
        es.put("toast_not_installed", "%s no está instalada");
        es.put("toast_cleared_mb", "Procesos cerrados • %d MB liberados");
        es.put("toast_cleared", "Procesos en segundo plano cerrados");
        es.put("ov_title", "Optimizando Rendimiento");
        es.put("ov_title_single", "Deteniendo App");
        es.put("ov_clearing", "Liberando memoria en segundo plano…");
        es.put("ov_stopping", "Deteniendo %s…");
        es.put("ov_done_both_one", "1 app detenida • %d MB liberados");
        es.put("ov_done_both_many", "%d apps detenidas • %d MB liberados");
        es.put("ov_done_one", "1 app detenida");
        es.put("ov_done_many", "%d apps detenidas");
        es.put("ov_done_all", "Todas las apps detenidas • Rendimiento optimizado");
        es.put("ov_single_done", "%s detenida");
        return es;
    }

    private static Map<String, String> buildFr() {
        Map<String, String> fr = new HashMap<>(150);
        fr.put("metric_ram", "RAM");
        fr.put("metric_disk", "DISK");
        fr.put("spot_boost_title", "Optimiser");
        fr.put("spot_bt_title", "Télécommandes et Accessoires");
        fr.put("spot_bt_sub", "Associer et gérer les appareils Bluetooth");
        fr.put("spot_wifi_title", "Réseau et Internet");
        fr.put("spot_wifi_sub", "Paramètres Wi-Fi et connexion");
        fr.put("spot_settings_title", "Paramètres OnyxTV");
        fr.put("spot_settings_sub", "OnyxTV v%s • Horloge, télécommande et MAJ");
        fr.put("spot_settings_update", "OnyxTV %s est prêt à être installé");
        fr.put("spot_remote_sub", "Personnaliser les boutons de la télécommande");
        fr.put("spot_hidden_sub", "Restaurer les apps masquées de l'accueil");
        fr.put("spot_protected_badge", "Protégée");
        fr.put("dock_all_hidden_title", "Toutes les apps sont masquées");
        fr.put("dock_all_hidden_sub", "Ouvrez Paramètres OnyxTV pour les restaurer");
        fr.put("bt_title", "Bluetooth");
        fr.put("bt_checking", "Vérification des appareils…");
        fr.put("bt_off", "Bluetooth désactivé");
        fr.put("bt_off_hint", "Activez Bluetooth dans Télécommandes et Accessoires.");
        fr.put("bt_summary", "%d connecté(s)  •  %d associé(s)");
        fr.put("bt_empty", "Aucun appareil associé.");
        fr.put("bt_connected", "Connecté");
        fr.put("bt_saved", "Enregistré");
        fr.put("bt_disconnect", "Déconnecter");
        fr.put("bt_disconnecting", "Déconnexion…");
        fr.put("bt_disconnected", "%s déconnecté");
        fr.put("bt_disconnect_failed", "Impossible de déconnecter %s");
        fr.put("bt_action", "Télécommandes et Accessoires");
        fr.put("wifi_title", "Réseau et Internet");
        fr.put("wifi_checking", "Vérification de la connexion…");
        fr.put("wifi_connected", "Connecté");
        fr.put("wifi_offline", "Hors ligne");
        fr.put("wifi_not_connected", "Non connecté");
        fr.put("wifi_row_network", "Réseau");
        fr.put("wifi_row_ip", "Adresse IP");
        fr.put("wifi_row_signal", "Signal");
        fr.put("wifi_row_speed", "Vitesse");
        fr.put("wifi_ethernet", "Ethernet");
        fr.put("wifi_wired", "Filaire");
        fr.put("wifi_excellent", "Excellent");
        fr.put("wifi_good", "Bon");
        fr.put("wifi_fair", "Moyen");
        fr.put("wifi_weak", "Faible");
        fr.put("wifi_action", "Paramètres Réseau");
        fr.put("set_title", "Paramètres OnyxTV");
        fr.put("set_clock", "Format d'horloge");
        fr.put("set_clock_24", "24 heures");
        fr.put("set_clock_12", "12 heures");
        fr.put("set_hidden", "Apps Masquées");
        fr.put("set_hidden_none", "Aucune");
        fr.put("set_hidden_count", "%d masquée(s) ›");
        fr.put("set_hidden_empty", "Aucune app masquée.\nAppui long sur une app pour la masquer.");
        fr.put("set_hidden_unhide", "Afficher");
        fr.put("set_hidden_restore_all", "Tout Restaurer");
        fr.put("set_hidden_restored", "Applications masquées restaurées");
        fr.put("set_remote", "Boutons Télécommande");
        fr.put("set_remote_count", "%d mappé(s) ›");
        fr.put("set_remote_add", "+ Mapper un Bouton");
        fr.put("set_remote_press", "Appuyez sur un bouton… (Retour pour annuler)");
        fr.put("set_remote_hint", "◀ ▶ ou OK changer  •  Appui long OK pour retirer");
        fr.put("set_remote_empty", "Aucun bouton mappé.");
        fr.put("set_service_off", "Service Télécommande Inactif");
        fr.put("set_service_fix", "Activer ›");
        fr.put("set_override_home", "Remplacer le Bouton Accueil");
        fr.put("set_on", "Activé");
        fr.put("set_off", "Désactivé");
        fr.put("set_tv_setup", "Configuration TV");
        fr.put("spot_setup_sub", "Activez les autorisations directement sur la TV");
        fr.put("setup_intro", "Activez ces options sur votre TV pour tout utiliser sans PC :");
        fr.put("setup_all_done", "✓ Prêt");
        fr.put("setup_remaining", "%d restants ›");
        fr.put("setup_done", "✓ Prêt");
        fr.put("setup_enable", "Activer ›");
        fr.put("setup_allow", "Autoriser ›");
        fr.put("setup_item_service", "Service Télécommande & Accueil");
        fr.put("setup_item_bt", "Appareils Bluetooth");
        fr.put("setup_item_wifi", "Nom du Réseau Wi-Fi");
        fr.put("setup_item_ota", "Mises à jour (OTA)");
        fr.put("perm_bt_needed", "Autorisation requise pour la liste");
        fr.put("perm_grant_bt", "Autoriser les Appareils Bluetooth");
        fr.put("perm_grant_wifi", "Afficher le Nom Wi-Fi (Position)");
        fr.put("set_back", "← Retour");
        fr.put("sub_jellyfin", "Serveur Média Personnel");
        fr.put("sub_youtube", "Vidéos et Streaming");
        fr.put("sub_smarttube", "YouTube sans pub");
        fr.put("sub_netflix", "Films et Séries");
        fr.put("sub_twitch", "Streaming en Direct");
        fr.put("sub_plex", "Serveur Média");
        fr.put("sub_spotify", "Musique et Podcasts");
        fr.put("sub_stremio", "Streaming Vidéo");
        fr.put("sub_kodi", "Centre Multimédia");
        fr.put("sub_disney", "Films et Originaux");
        fr.put("sub_prime", "Prime Video");
        fr.put("sub_vlc", "Lecteur Multimédia");
        fr.put("sub_appletv", "Originaux et Cinéma");
        fr.put("sub_max", "Films et Séries");
        fr.put("sub_emby", "Serveur Média");
        fr.put("sub_moonlight", "Streaming Jeux PC");
        fr.put("sub_tivimate", "TV en Direct et IPTV");
        fr.put("sub_crunchyroll", "Streaming Anime");
        fr.put("sub_playstore", "Apps et Mises à jour");
        fr.put("sub_settings", "Préférences Système");
        fr.put("upd_title", "Mise à jour");
        fr.put("upd_avail", "Mise à jour disponible");
        fr.put("upd_ver_new", "Installée v%s  →  Nouvelle %s");
        fr.put("upd_ver_cur", "Installée v%s  •  À jour");
        fr.put("upd_checking", "Recherche de la dernière version sur GitHub…");
        fr.put("upd_btn_checking", "Vérification…");
        fr.put("upd_latest", "Vous utilisez la dernière version d'OnyxTV.");
        fr.put("upd_btn_check", "Vérifier les mises à jour");
        fr.put("upd_btn_now", "Mettre à jour");
        fr.put("upd_downloading", "Téléchargement de %s…");
        fr.put("upd_downloading_pct", "Téléchargement… %d%%");
        fr.put("upd_btn_downloading", "Téléchargement…");
        fr.put("upd_opening_installer", "Ouverture de l'installeur…");
        fr.put("upd_btn_installing", "Installation…");
        fr.put("upd_updated", "OnyxTV mis à jour");
        fr.put("upd_cancelled", "Mise à jour annulée");
        fr.put("upd_failed", "Échec de l'installation");
        fr.put("upd_no_installer", "Impossible d'ouvrir l'installeur");
        fr.put("app_default_sub", "Application");
        fr.put("menu_open", "Ouvrir");
        fr.put("menu_rearrange", "Réorganiser les apps");
        fr.put("rearrange_title", "Réorganiser les apps");
        fr.put("rearrange_pick", "OK pour saisir une app • Retour pour terminer");
        fr.put("rearrange_move", "Déplacer avec ◀ ▶ • OK pour déposer");
        fr.put("menu_force_stop", "Forcer l'arrêt");
        fr.put("menu_hide", "Masquer l'app");
        fr.put("menu_info", "Infos sur l'app");
        fr.put("menu_protect", "Protéger du Nettoyage");
        fr.put("menu_unprotect", "Inclure au Nettoyage");
        fr.put("menu_uninstall", "Désinstaller");
        fr.put("toast_protected", "%s protégée du Nettoyage");
        fr.put("toast_unprotected", "%s incluse au Nettoyage");
        fr.put("remote_action_refresh", "Optimiser Performances");
        fr.put("toast_hidden", "%s masquée • Restaurer dans Paramètres OnyxTV");
        fr.put("toast_cannot_launch", "Impossible d'ouvrir %s");
        fr.put("toast_not_installed", "%s n'est pas installée");
        fr.put("toast_cleared_mb", "Processus nettoyés • %d Mo libérés");
        fr.put("toast_cleared", "Processus en arrière-plan nettoyés");
        fr.put("ov_title", "Optimisation");
        fr.put("ov_title_single", "Arrêt de l'application");
        fr.put("ov_clearing", "Libération de la mémoire…");
        fr.put("ov_stopping", "Arrêt de %s…");
        fr.put("ov_done_both_one", "1 app arrêtée • %d Mo libérés");
        fr.put("ov_done_both_many", "%d apps arrêtées • %d Mo libérés");
        fr.put("ov_done_one", "1 app arrêtée");
        fr.put("ov_done_many", "%d apps arrêtées");
        fr.put("ov_done_all", "Toutes les apps arrêtées • Optimisé");
        fr.put("ov_single_done", "%s arrêtée");
        return fr;
    }

    private static Map<String, String> buildIt() {
        Map<String, String> it = new HashMap<>(150);
        it.put("metric_ram", "RAM");
        it.put("metric_disk", "DISCO");
        it.put("spot_boost_title", "Ottimizza Prestazioni");
        it.put("spot_bt_title", "Telecomandi e Accessori");
        it.put("spot_bt_sub", "Associa e gestisci dispositivi Bluetooth");
        it.put("spot_wifi_title", "Rete e Internet");
        it.put("spot_wifi_sub", "Impostazioni Wi-Fi e connessione");
        it.put("spot_settings_title", "Impostazioni OnyxTV");
        it.put("spot_settings_sub", "OnyxTV v%s • Orologio, telecomando e aggiornamenti");
        it.put("spot_settings_update", "OnyxTV %s è pronto per l'installazione");
        it.put("spot_remote_sub", "Personalizza i tasti del telecomando");
        it.put("spot_hidden_sub", "Ripristina le app nascoste dalla home");
        it.put("spot_protected_badge", "Protetta");
        it.put("dock_all_hidden_title", "Tutte le app nascoste");
        it.put("dock_all_hidden_sub", "Apri Impostazioni OnyxTV per ripristinarle");
        it.put("bt_title", "Bluetooth");
        it.put("bt_checking", "Controllo dispositivi…");
        it.put("bt_off", "Bluetooth disattivato");
        it.put("bt_off_hint", "Attiva Bluetooth in Telecomandi e Accessori.");
        it.put("bt_summary", "%d connessi  •  %d associati");
        it.put("bt_empty", "Nessun dispositivo associato.");
        it.put("bt_connected", "Connesso");
        it.put("bt_saved", "Salvato");
        it.put("bt_disconnect", "Disconnetti");
        it.put("bt_disconnecting", "Disconnessione…");
        it.put("bt_disconnected", "%s disconnesso");
        it.put("bt_disconnect_failed", "Impossibile disconnettere %s");
        it.put("bt_action", "Telecomandi e Accessori");
        it.put("wifi_title", "Rete e Internet");
        it.put("wifi_checking", "Verifica connessione…");
        it.put("wifi_connected", "Connesso");
        it.put("wifi_offline", "Offline");
        it.put("wifi_not_connected", "Non connesso");
        it.put("wifi_row_network", "Rete");
        it.put("wifi_row_ip", "Indirizzo IP");
        it.put("wifi_row_signal", "Segnale");
        it.put("wifi_row_speed", "Velocità");
        it.put("wifi_ethernet", "Ethernet");
        it.put("wifi_wired", "Cavo");
        it.put("wifi_excellent", "Eccellente");
        it.put("wifi_good", "Buono");
        it.put("wifi_fair", "Discreto");
        it.put("wifi_weak", "Debole");
        it.put("wifi_action", "Impostazioni Rete");
        it.put("set_title", "Impostazioni OnyxTV");
        it.put("set_clock", "Formato Orologio");
        it.put("set_clock_24", "24 ore");
        it.put("set_clock_12", "12 ore");
        it.put("set_hidden", "App Nascoste");
        it.put("set_hidden_none", "Nessuna");
        it.put("set_hidden_count", "%d nascoste ›");
        it.put("set_hidden_empty", "Nessuna app nascosta.\nTieni premuto su un'app per nasconderla.");
        it.put("set_hidden_unhide", "Mostra");
        it.put("set_hidden_restore_all", "Ripristina Tutte");
        it.put("set_hidden_restored", "App nascoste ripristinate");
        it.put("set_remote", "Tasti Telecomando");
        it.put("set_remote_count", "%d mappati ›");
        it.put("set_remote_add", "+ Mappa un Tasto");
        it.put("set_remote_press", "Premi un tasto del telecomando… (Indietro per annullare)");
        it.put("set_remote_hint", "◀ ▶ o OK cambia  •  Tieni OK per rimuovere");
        it.put("set_remote_empty", "Nessun tasto mappato.");
        it.put("set_service_off", "Servizio Telecomando Disattivo");
        it.put("set_service_fix", "Attiva ›");
        it.put("set_override_home", "Sostituisci Tasto Home");
        it.put("set_on", "Attivo");
        it.put("set_off", "Disattivo");
        it.put("set_tv_setup", "Configurazione TV");
        it.put("spot_setup_sub", "Attiva i permessi direttamente sulla TV");
        it.put("setup_intro", "Attivali direttamente sulla TV per usare tutto senza PC:");
        it.put("setup_all_done", "✓ Pronto");
        it.put("setup_remaining", "%d rimasti ›");
        it.put("setup_done", "✓ Pronto");
        it.put("setup_enable", "Attiva ›");
        it.put("setup_allow", "Consenti ›");
        it.put("setup_item_service", "Servizio Telecomando e Home");
        it.put("setup_item_bt", "Dispositivi Bluetooth");
        it.put("setup_item_wifi", "Nome Rete Wi-Fi");
        it.put("setup_item_ota", "Aggiornamenti App (OTA)");
        it.put("perm_bt_needed", "Permesso necessario per i dispositivi");
        it.put("perm_grant_bt", "Consenti Dispositivi Bluetooth");
        it.put("perm_grant_wifi", "Mostra Nome Wi-Fi (Posizione)");
        it.put("set_back", "← Indietro");
        it.put("sub_jellyfin", "Media Server Personale");
        it.put("sub_youtube", "Video e Streaming");
        it.put("sub_smarttube", "YouTube senza pubblicità");
        it.put("sub_netflix", "Film e Serie");
        it.put("sub_twitch", "Streaming Live");
        it.put("sub_plex", "Media Server");
        it.put("sub_spotify", "Musica e Podcast");
        it.put("sub_stremio", "Streaming Video");
        it.put("sub_kodi", "Media Center");
        it.put("sub_disney", "Film e Originali");
        it.put("sub_prime", "Prime Video");
        it.put("sub_vlc", "Lettore Multimediale");
        it.put("sub_appletv", "Originali e Cinema");
        it.put("sub_max", "Film e Serie");
        it.put("sub_emby", "Media Server");
        it.put("sub_moonlight", "Streaming Giochi PC");
        it.put("sub_tivimate", "TV Live e IPTV");
        it.put("sub_crunchyroll", "Streaming Anime");
        it.put("sub_playstore", "App e Aggiornamenti");
        it.put("sub_settings", "Preferenze Sistema");
        it.put("upd_title", "Aggiornamento");
        it.put("upd_avail", "Aggiornamento Disponibile");
        it.put("upd_ver_new", "Installata v%s  →  Nuova %s");
        it.put("upd_ver_cur", "Installata v%s  •  Aggiornata");
        it.put("upd_checking", "Controllo ultima versione su GitHub…");
        it.put("upd_btn_checking", "Verifica…");
        it.put("upd_latest", "Stai usando l'ultima versione di OnyxTV.");
        it.put("upd_btn_check", "Cerca Aggiornamenti");
        it.put("upd_btn_now", "Aggiorna Ora");
        it.put("upd_downloading", "Download di %s…");
        it.put("upd_downloading_pct", "Download… %d%%");
        it.put("upd_btn_downloading", "Download…");
        it.put("upd_opening_installer", "Apertura installer…");
        it.put("upd_btn_installing", "Installazione…");
        it.put("upd_updated", "OnyxTV aggiornato");
        it.put("upd_cancelled", "Aggiornamento annullato");
        it.put("upd_failed", "Installazione fallita");
        it.put("upd_no_installer", "Impossibile aprire l'installer");
        it.put("app_default_sub", "Applicazione");
        it.put("menu_open", "Apri App");
        it.put("menu_rearrange", "Riordina App");
        it.put("rearrange_title", "Riordina App");
        it.put("rearrange_pick", "Premi OK per spostare un'app • Indietro per finire");
        it.put("rearrange_move", "Sposta con ◀ ▶ • Premi OK per rilasciare");
        it.put("menu_force_stop", "Interruzione Forzata");
        it.put("menu_hide", "Nascondi App");
        it.put("menu_info", "Info App");
        it.put("menu_protect", "Proteggi da Ottimizzazione");
        it.put("menu_unprotect", "Includi in Ottimizzazione");
        it.put("menu_uninstall", "Disinstalla");
        it.put("toast_protected", "%s protetta da Ottimizzazione");
        it.put("toast_unprotected", "%s inclusa in Ottimizzazione");
        it.put("remote_action_refresh", "Ottimizza Prestazioni");
        it.put("toast_hidden", "%s nascosta • Ripristina in Impostazioni OnyxTV");
        it.put("toast_cannot_launch", "Impossibile aprire %s");
        it.put("toast_not_installed", "%s non è installata");
        it.put("toast_cleared_mb", "Processi puliti • %d MB liberati");
        it.put("toast_cleared", "Processi in background puliti");
        it.put("ov_title", "Ottimizzazione");
        it.put("ov_title_single", "Chiusura App");
        it.put("ov_clearing", "Pulizia memoria in background…");
        it.put("ov_stopping", "Chiusura di %s…");
        it.put("ov_done_both_one", "1 app chiusa • %d MB liberati");
        it.put("ov_done_both_many", "%d app chiuse • %d MB liberati");
        it.put("ov_done_one", "1 app chiusa");
        it.put("ov_done_many", "%d app chiuse");
        it.put("ov_done_all", "Tutte le app chiuse • Prestazioni ottimizzate");
        it.put("ov_single_done", "%s chiusa");
        return it;
    }
}
