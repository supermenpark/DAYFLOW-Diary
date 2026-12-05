
package com.supermenpark.dayflowdiary

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

class DiaryLockActivity : FragmentActivity() {

    private var authenticationStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authenticateDiary()
    }

    private fun authenticateDiary() {
        if (authenticationStarted || isFinishing) return

        authenticationStarted = true

        val authenticators =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

        val manager = BiometricManager.from(this)
        val availability = manager.canAuthenticate(authenticators)

        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            authenticationStarted = false

            AlertDialog.Builder(this)
                .setTitle("DAYFLOW Diary 잠금")
                .setMessage(
                    "지문인식 또는 휴대폰 화면 잠금을 사용할 수 없습니다.\n\n" +
                    "휴대폰 설정에서 지문과 PIN 또는 비밀번호를 등록한 뒤 다시 실행해 주세요."
                )
                .setCancelable(false)
                .setPositiveButton("확인") { _, _ ->
                    finish()
                }
                .show()

            return
        }

        val executor = ContextCompat.getMainExecutor(this)

        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {

                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    super.onAuthenticationSucceeded(result)

                    if (isFinishing || isDestroyed) return

                    val intent = Intent(
                        this@DiaryLockActivity,
                        MainActivity::class.java
                    )

                    startActivity(intent)
                    finish()
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()

                    Toast.makeText(
                        this@DiaryLockActivity,
                        "등록된 지문이 아닙니다. 다시 시도해 주세요.",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence
                ) {
                    super.onAuthenticationError(errorCode, errString)

                    if (!isFinishing) {
                        Toast.makeText(
                            this@DiaryLockActivity,
                            "인증이 취소되었습니다.",
                            Toast.LENGTH_SHORT
                        ).show()

                        finish()
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("DAYFLOW Diary")
            .setSubtitle("나만의 비밀 일기장")
            .setDescription("지문 또는 휴대폰 잠금으로 본인 인증을 해주세요.")
            .setAllowedAuthenticators(authenticators)
            .build()

        prompt.authenticate(promptInfo)
    }
}
