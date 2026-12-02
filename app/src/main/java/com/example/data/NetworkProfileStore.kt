package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.network.FtpProtocolMode
import com.example.network.FtpServerProfile
import com.example.network.SmbServerProfile
import com.example.network.WifiTransferConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.networkDataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_network_prefs")

data class StoredNetworkState(
    val ftpProfiles: List<FtpServerProfile> = emptyList(),
    val smbProfiles: List<SmbServerProfile> = emptyList(),
    val wifiConfig: WifiTransferConfig = WifiTransferConfig(),
)

class NetworkProfileStore(private val context: Context) {

    private object Keys {
        val FTP_PROFILES_JSON = stringPreferencesKey("ftp_profiles_json")
        val SMB_PROFILES_JSON = stringPreferencesKey("smb_profiles_json")
        val WIFI_PORT = intPreferencesKey("wifi_server_port")
        val WIFI_ROOT_PATH = stringPreferencesKey("wifi_server_root_path")
        val WIFI_READ_ONLY = booleanPreferencesKey("wifi_server_read_only")
        val WIFI_PIN_CODE = stringPreferencesKey("wifi_server_pin_code")
    }

    val stateFlow: Flow<StoredNetworkState> = context.networkDataStore.data.map { prefs ->
        StoredNetworkState(
            ftpProfiles = parseFtpProfiles(prefs[Keys.FTP_PROFILES_JSON].orEmpty()),
            smbProfiles = parseSmbProfiles(prefs[Keys.SMB_PROFILES_JSON].orEmpty()),
            wifiConfig = WifiTransferConfig(
                port = (prefs[Keys.WIFI_PORT] ?: 8080).coerceIn(1024, 65535),
                rootPath = prefs[Keys.WIFI_ROOT_PATH].orEmpty(),
                readOnly = prefs[Keys.WIFI_READ_ONLY] ?: false,
                pinCode = prefs[Keys.WIFI_PIN_CODE].orEmpty(),
            ),
        )
    }

    suspend fun saveFtpProfile(profile: FtpServerProfile) {
        context.networkDataStore.edit { prefs ->
            val list = parseFtpProfiles(prefs[Keys.FTP_PROFILES_JSON].orEmpty()).toMutableList()
            val idx = list.indexOfFirst { it.id == profile.id }
            if (idx >= 0) list[idx] = profile else list.add(0, profile)
            prefs[Keys.FTP_PROFILES_JSON] = encodeFtpProfiles(list)
        }
    }

    suspend fun deleteFtpProfile(profileId: String) {
        context.networkDataStore.edit { prefs ->
            val list = parseFtpProfiles(prefs[Keys.FTP_PROFILES_JSON].orEmpty())
                .filterNot { it.id == profileId }
            prefs[Keys.FTP_PROFILES_JSON] = encodeFtpProfiles(list)
        }
    }

    suspend fun saveSmbProfile(profile: SmbServerProfile) {
        context.networkDataStore.edit { prefs ->
            val list = parseSmbProfiles(prefs[Keys.SMB_PROFILES_JSON].orEmpty()).toMutableList()
            val idx = list.indexOfFirst { it.id == profile.id }
            if (idx >= 0) list[idx] = profile else list.add(0, profile)
            prefs[Keys.SMB_PROFILES_JSON] = encodeSmbProfiles(list)
        }
    }

    suspend fun deleteSmbProfile(profileId: String) {
        context.networkDataStore.edit { prefs ->
            val list = parseSmbProfiles(prefs[Keys.SMB_PROFILES_JSON].orEmpty())
                .filterNot { it.id == profileId }
            prefs[Keys.SMB_PROFILES_JSON] = encodeSmbProfiles(list)
        }
    }

    suspend fun saveWifiTransferConfig(config: WifiTransferConfig) {
        context.networkDataStore.edit { prefs ->
            prefs[Keys.WIFI_PORT] = config.port.coerceIn(1024, 65535)
            prefs[Keys.WIFI_ROOT_PATH] = config.rootPath
            prefs[Keys.WIFI_READ_ONLY] = config.readOnly
            prefs[Keys.WIFI_PIN_CODE] = config.pinCode.trim()
        }
    }

    private fun parseFtpProfiles(raw: String): List<FtpServerProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val proto = runCatching {
                        FtpProtocolMode.valueOf(o.optString("protocol", FtpProtocolMode.FTP.name))
                    }.getOrDefault(FtpProtocolMode.FTP)
                    add(
                        FtpServerProfile(
                            id = o.optString("id"),
                            name = o.optString("name", "FTP Server"),
                            host = o.optString("host"),
                            port = o.optInt("port", proto.defaultPort),
                            protocol = proto,
                            anonymous = o.optBoolean("anonymous", false),
                            username = o.optString("username"),
                            password = o.optString("password"),
                            passiveMode = o.optBoolean("passiveMode", true),
                            initialPath = o.optString("initialPath", "/"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeFtpProfiles(profiles: List<FtpServerProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("host", p.host)
                    put("port", p.port)
                    put("protocol", p.protocol.name)
                    put("anonymous", p.anonymous)
                    put("username", p.username)
                    put("password", p.password)
                    put("passiveMode", p.passiveMode)
                    put("initialPath", p.initialPath)
                }
            )
        }
        return arr.toString()
    }

    private fun parseSmbProfiles(raw: String): List<SmbServerProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        SmbServerProfile(
                            id = o.optString("id"),
                            name = o.optString("name", "Windows Share"),
                            host = o.optString("host"),
                            port = o.optInt("port", 445),
                            shareName = o.optString("shareName"),
                            domain = o.optString("domain"),
                            guest = o.optBoolean("guest", false),
                            username = o.optString("username"),
                            password = o.optString("password"),
                            initialPath = o.optString("initialPath"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeSmbProfiles(profiles: List<SmbServerProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("host", p.host)
                    put("port", p.port)
                    put("shareName", p.shareName)
                    put("domain", p.domain)
                    put("guest", p.guest)
                    put("username", p.username)
                    put("password", p.password)
                    put("initialPath", p.initialPath)
                }
            )
        }
        return arr.toString()
    }
}
