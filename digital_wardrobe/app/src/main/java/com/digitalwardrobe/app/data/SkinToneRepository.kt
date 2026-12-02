package com.digitalwardrobe.app.data

interface SkinToneRepository {
    suspend fun getSkinTone(): SkinToneProfile?
    suspend fun getShopSuggestions(): ShopSuggestions
    suspend fun analyzeSkinTone(jpeg: ByteArray): SkinToneProfile
    suspend fun clearSkinTone()
}

class AppSkinToneRepository(
    private val api: AppApi,
    private val sessionProvider: suspend () -> Session,
    private val sessionUpdated: (Session) -> Unit = {},
) : SkinToneRepository {
    override suspend fun getSkinTone(): SkinToneProfile? {
        val (profile, session) = api.getSkinTone(sessionProvider())
        sessionUpdated(session)
        return profile
    }

    override suspend fun getShopSuggestions(): ShopSuggestions {
        val (suggestions, session) = api.shopSuggestions(sessionProvider())
        sessionUpdated(session)
        return suggestions
    }

    override suspend fun analyzeSkinTone(jpeg: ByteArray): SkinToneProfile {
        val (profile, session) = api.analyzeSkinTone(jpeg, sessionProvider())
        sessionUpdated(session)
        return profile
    }

    override suspend fun clearSkinTone() {
        val (_, session) = api.clearSkinTone(sessionProvider())
        sessionUpdated(session)
    }
}
