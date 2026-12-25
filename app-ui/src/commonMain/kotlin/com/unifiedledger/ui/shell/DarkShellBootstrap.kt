package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CancellationException

@Composable
internal fun DarkShellCatalogBootstrapEffect(
    readGateway: DarkLedgerReadGateway?,
    onBootstrapChanged: () -> Unit,
) {
    LaunchedEffect(readGateway) {
        val gateway = readGateway ?: return@LaunchedEffect
        val result =
            try {
                gateway.bootstrapCatalog(manual = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogBootstrapResult()
            }
        if (result.changed) onBootstrapChanged()
    }
}
