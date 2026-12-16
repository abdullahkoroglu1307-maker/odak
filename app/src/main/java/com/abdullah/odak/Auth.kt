package com.abdullah.odak

import android.app.Activity
import android.app.AlertDialog
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast

/** Veli doğrulaması: parmak izi (açıksa), olmazsa veli şifresi. */
object Auth {

    fun parent(act: Activity, u: Ui, onOk: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 28 && Store.bioOn) {
            try {
                val prompt = BiometricPrompt.Builder(act)
                    .setTitle("Veli doğrulaması")
                    .setSubtitle("Parmak izini okut")
                    .setNegativeButton("Şifre kullan", act.mainExecutor) { _, _ -> pin(act, u, onOk) }
                    .build()
                prompt.authenticate(CancellationSignal(), act.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onOk()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON
                        ) return
                        pin(act, u, onOk)
                    }
                })
                return
            } catch (e: Exception) {
                // Parmak izi kullanılamıyor, şifreye geç
            }
        }
        pin(act, u, onOk)
    }

    fun pin(act: Activity, u: Ui, onOk: () -> Unit) {
        val e = u.input("Veli şifresi", numeric = true)
        val box = u.col(20)
        box.addView(e)
        AlertDialog.Builder(act)
            .setTitle("Veli şifresi")
            .setView(box)
            .setPositiveButton("Tamam") { _, _ ->
                if (e.text.toString() == Store.pin && Store.pin.isNotEmpty()) onOk()
                else Toast.makeText(act, "Şifre yanlış", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    /** Veli serbest modu: ekran kapanana kadar telefon kilitsiz, odak sayacı arkada sürer. */
    fun freePhone(act: Activity) {
        Store.parentFree = true
        Store.parentFreeAt = System.currentTimeMillis()
        Store.log("Veli telefonu serbest bıraktı (ekran kapanınca kilit döner)")
        Toast.makeText(act, "Ekran kapanana kadar telefon serbest", Toast.LENGTH_LONG).show()
        act.moveTaskToBack(true)
    }
}
