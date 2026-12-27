package com.example.util

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.sync.KeystoreSyncCredentialsStore
import com.example.sync.SYNC_STATE_STORE
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** Sao lưu Android tắt; key AI, token và con trỏ đồng bộ vẫn bị loại khi chuyển máy hoặc khi bật lại sao lưu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRulesTest {
    // Tên lấy từ code: đổi tên file mà quên sửa cấu hình thì test trượt
    private val expected = setOf(
        "exclude sharedpref/${AiConfigHelper.PREFS_NAME}.xml",
        "exclude sharedpref/${KeystoreSyncCredentialsStore.PREFS}.xml",
        "exclude file/datastore/$SYNC_STATE_STORE.preferences_pb"
    )

    @Test
    fun androidBackup_isOff() {
        val flags = ApplicationProvider.getApplicationContext<Context>().applicationInfo.flags
        assertEquals(0, flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test
    fun android11AndOlder_excludesOnlySecrets() {
        assertEquals(mapOf("full-backup-content" to expected), rulesBySection(R.xml.backup_rules))
    }

    @Test
    fun android12AndNewer_excludesOnlySecrets_inCloudAndDeviceTransfer() {
        assertEquals(
            mapOf("cloud-backup" to expected, "device-transfer" to expected),
            rulesBySection(R.xml.data_extraction_rules)
        )
    }

    private fun rulesBySection(xml: Int): Map<String, Set<String>> {
        val parser = ApplicationProvider.getApplicationContext<Context>().resources.getXml(xml)
        val rules = mutableMapOf<String, MutableSet<String>>()
        var section = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.name == "include" || parser.name == "exclude") {
                val path = "${parser.getAttributeValue(null, "domain")}/${parser.getAttributeValue(null, "path")}"
                rules.getOrPut(section) { mutableSetOf() } += "${parser.name} $path"
            } else {
                section = parser.name
            }
        }
        return rules
    }
}
