package com.kyant.backdrop.catalog.utils

// Android-only equivalent of the upstream expect/actual frame clock.
internal suspend fun awaitFrame() {
    kotlinx.coroutines.android.awaitFrame()
}
