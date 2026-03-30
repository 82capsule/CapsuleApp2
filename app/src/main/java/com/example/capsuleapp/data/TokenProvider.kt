package com.example.capsuleapp.data

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object TokenProvider {
    private const val SCOPE = "oauth2:https://www.googleapis.com/auth/spreadsheets"

    suspend fun getAccessToken(context: Context): String = withContext(Dispatchers.IO) {
        val acct = GoogleSignIn.getLastSignedInAccount(context)
            ?: throw IllegalStateException("Google 로그인 필요")
        val account: Account = acct.account ?: throw IllegalStateException("계정 정보 없음")
        GoogleAuthUtil.getToken(context, account, SCOPE)
    }

    fun bearer(token: String) = "Bearer $token"
}
