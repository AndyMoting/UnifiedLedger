package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@Composable
internal fun DarkManagerCounterpartyTab(
    items: List<DarkCounterpartyItem>,
    controller: DarkTagMerchantManagerController,
    scope: CoroutineScope,
    onCatalogChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    var nameInput by rememberSaveable { mutableStateOf("") }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DarkManagerTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                placeholder = "往来对象名称",
                enabled = !controller.busy,
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(132.dp)) {
                DarkPrimaryButton(
                    text = "新建往来对象",
                    enabled = !controller.busy && nameInput.isNotBlank(),
                    onClick = {
                        val name = nameInput
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            val result = controller.createCounterparty(name)
                            if (result is DarkCounterpartyCommandOutcome.Accepted) {
                                nameInput = ""
                                onCatalogChanged()
                            }
                        }
                    },
                )
            }
        }
        if (items.isEmpty()) {
            Text(
                text = "还没有往来对象，先新建一个吧。",
                color = colors.muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        items.forEach { item ->
            val renaming = renamingId == item.id.value
            DarkManagerCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.name,
                        color = if (item.active) colors.ink else colors.muted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!item.active) {
                        Text(
                            text = "已停用",
                            color = colors.faint,
                            fontSize = 11.sp,
                        )
                    }
                }
                if (renaming) {
                    DarkManagerTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        placeholder = "新名称",
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            DarkSecondaryButton(
                                text = "取消",
                                enabled = !controller.busy,
                                onClick = { renamingId = null },
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            DarkPrimaryButton(
                                text = if (controller.busy) "正在保存…" else "保存名称",
                                enabled = !controller.busy && renameText.isNotBlank(),
                                onClick = {
                                    val name = renameText
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        val result = controller.renameCounterparty(item, name)
                                        if (result is DarkCounterpartyCommandOutcome.Accepted) {
                                            renamingId = null
                                            onCatalogChanged()
                                        }
                                    }
                                },
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DarkManagerActionText(
                            text = "改名",
                            enabled = !controller.busy,
                            onClick = {
                                renamingId = item.id.value
                                renameText = item.name
                                controller.clearFeedback()
                            },
                        )
                        DarkManagerActionText(
                            text = if (item.active) "停用" else "启用",
                            enabled = !controller.busy,
                            onClick = {
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    val result = controller.setCounterpartyActive(item, !item.active)
                                    if (result is DarkCounterpartyCommandOutcome.Accepted) onCatalogChanged()
                                }
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
