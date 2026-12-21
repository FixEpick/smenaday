package com.smenaday.app.ui.feature.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.GooglePlayServicesNotAvailableException
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

private const val TAG = "QrScanHelper"

/**
 * Безопасный запуск Google Code Scanner.
 *
 * Не даёт приложению упасть, если на устройстве нет сервисов Google Play,
 * камеры или модуля сканера: такие случаи (включая [MlKitException] и
 * [ActivityNotFoundException]) превращаются в вызов [onFailure].
 *
 * @param onRawValue распознанный текст QR-кода (null — код без текста).
 * @param onFailure запуск не удался; аргумент — техническая причина для лога.
 */
internal fun launchQrScanner(
    activity: Activity,
    onRawValue: (String?) -> Unit,
    onFailure: (String?) -> Unit
) {
    val gmsStatus = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activity)
    }.getOrDefault(ConnectionResult.SERVICE_MISSING)
    if (gmsStatus != ConnectionResult.SUCCESS) {
        Log.w(TAG, "Google Play services unavailable: status=$gmsStatus")
        onFailure("Google Play services status $gmsStatus")
        return
    }
    try {
        GmsBarcodeScanning.getClient(activity)
            .startScan()
            .addOnSuccessListener { result -> onRawValue(result.rawValue) }
            .addOnFailureListener { error ->
                // Закрытие сканера пользователем — не ошибка
                if (!isScanCancelled(error)) {
                    Log.w(TAG, "QR scan failed", error)
                    onFailure(error.message)
                }
            }
    } catch (e: MlKitException) {
        Log.w(TAG, "ML Kit scanner unavailable", e)
        onFailure(e.message)
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "Scanner activity not found", e)
        onFailure(e.message)
    } catch (e: GooglePlayServicesNotAvailableException) {
        Log.w(TAG, "Google Play services not available", e)
        onFailure(e.message)
    } catch (e: IllegalStateException) {
        Log.w(TAG, "Scanner can't be started", e)
        onFailure(e.message)
    } catch (e: NoClassDefFoundError) {
        Log.w(TAG, "Scanner library is missing", e)
        onFailure(e.message)
    }
}

/** Пользователь сам закрыл сканер (отмена — не ошибка). */
private fun isScanCancelled(error: Throwable?): Boolean =
    (error as? ApiException)?.statusCode == CommonStatusCodes.CANCELED
