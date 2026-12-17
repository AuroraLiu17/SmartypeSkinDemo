package com.smartype.skinlab.platform

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle

const val SPATIAL_DATA = "com.picovr.permission.SPATIAL_DATA"

internal fun Context.hasSpaceGrant() = checkSelfPermission(SPATIAL_DATA)==PackageManager.PERMISSION_GRANTED

class PermissionActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) return
        if (hasSpaceGrant()) complete()
        else requestPermissions(arrayOf(SPATIAL_DATA), 71)
    }
    override fun onRequestPermissionsResult(request: Int, names: Array<out String>, status: IntArray) {
        super.onRequestPermissionsResult(request,names,status)
        if (request==71) complete()
    }
    private fun complete() {
        val lab=(application as SpatialApplication).lab
        if (hasSpaceGrant()) lab.requestStage=true
        else lab.message="未允许空间数据，仍可用空间预览。可在系统设置中授权"
        finish()
    }
}

class DocumentActivity : Activity() {
    private val lab get() = (application as SpatialApplication).lab
    private val token get() = intent.getStringExtra("export")
    private val audioToken get() = intent.getStringExtra("audioSkin")
    private val audioKey get() = intent.getStringExtra("audioKey")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state!=null) return
        val save=token!=null
        val base=intent.getStringExtra("base")?.removeSuffix(".custom")?.take(57)
        val pick=Intent(if(save) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type=when { save -> "application/json"; audioToken!=null -> "audio/*"; else -> "*/*" }
            if(audioToken!=null) putExtra(Intent.EXTRA_ALLOW_MULTIPLE,audioKey==null)
            if(save) putExtra(Intent.EXTRA_TITLE,base+".custom.skin.json")
            addFlags(if(save) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_LOCAL_ONLY,true)
        }
        try {
            startActivityForResult(pick,72)
        } catch (_: android.content.ActivityNotFoundException) {
            fallback()
        } catch (_: SecurityException) {
            fallback()
        }
    }
    private fun fallback() {
        if (audioToken!=null) lab.browseAudio(audioKey)
        else if (token!=null) lab.export(null,token) else lab.scan()
        finish()
    }
    override fun onActivityResult(request: Int, result: Int, intent: Intent?) {
        super.onActivityResult(request,result,intent)
        val uri=intent?.data
        if (request==72 && result==RESULT_OK && audioToken!=null) {
            val items=intent?.clipData
            val picked=if(items!=null) (0 until minOf(items.itemCount,9)).mapNotNull { items.getItemAt(it).uri }
                else listOfNotNull(uri)
            if(items!=null && items.itemCount>8) lab.message="一次最多选择 8 个音效，原键音已保留"
            else lab.audioDocuments(picked,audioToken,audioKey)
        } else if (request==72 && result==RESULT_OK && uri!=null) {
            if(token!=null) lab.export(uri,token) else lab.document(uri)
        }
        else lab.message="已取消选择，皮肤保持不变"
        finish()
    }
}
