package com.starmap.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starmap.app.ai.AskController
import com.starmap.app.ai.AskController.Phase
import com.starmap.app.ai.AskTurn

/** What the AI is, and what leaves the phone. Google's terms ask apps to say the second part. */
internal const val ASK_NOTICE =
    "Answers are written on this phone by Gemini Nano and can be wrong. Google's AI software sends Google " +
        "usage data, such as speed, errors and the size of a question. Google does not list the questions " +
        "themselves as part of that."

/** "Ask about this": a short chat about one object, with the phone's own AI. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskSheet(controller: AskController) {
    val session by controller.session.collectAsState()
    val s = session ?: return
    var draft by rememberSaveable(s.subject.title) { mutableStateOf("") }
    val send = {
        if (draft.isNotBlank() && !s.busy) {
            controller.ask(draft)
            draft = ""
        }
    }
    // While typing, the answer matters more than the suggestions and the small print.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    InWindowSheet(onDismiss = controller::close, modifier = if (typing) Modifier.statusBarsPadding().imePadding() else Modifier) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Filled.AutoAwesome, Hud.Gold, size = 38.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(s.subject.title, color = Hud.Text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Text("Ask about this", color = Hud.TextDim, fontSize = 12.sp)
                }
                IconButton(onClick = controller::close) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Hud.TextDim)
                }
            }
            Spacer(Modifier.height(10.dp))

            when (val phase = s.phase) {
                Phase.NeedsDownload -> {
                    Body("Your phone needs to download its AI model first. It can be large, so Wi-Fi is best.")
                    Spacer(Modifier.height(12.dp))
                    ActionPill(Icons.Filled.Download, "Download", primary = true, onClick = controller::download)
                }
                is Phase.DownloadFailed -> {
                    Body(phase.message)
                    Spacer(Modifier.height(12.dp))
                    ActionPill(Icons.Filled.Download, "Try again", primary = true, onClick = controller::download)
                }
                is Phase.Downloading -> {
                    val p = phase.progress
                    val known = p != null && p.totalBytes > 0
                    Body(
                        "Downloading the AI model" +
                            if (known) " · ${p!!.doneBytes / 1_000_000} of ${p.totalBytes / 1_000_000} MB" else "…",
                    )
                    Spacer(Modifier.height(12.dp))
                    if (known) {
                        LinearProgressIndicator(
                            progress = { (p!!.doneBytes.toFloat() / p.totalBytes).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(), color = Hud.Gold, trackColor = Color(0x22FFFFFF),
                        )
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Hud.Gold, trackColor = Color(0x22FFFFFF))
                    }
                }
                Phase.Ready -> {
                    val scroll = rememberScrollState()
                    // Keep the newest words in view as they arrive.
                    LaunchedEffect(s.turns.size, scroll.maxValue, typing) { scroll.scrollTo(scroll.maxValue) }
                    Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 360.dp).verticalScroll(scroll)) {
                        s.turns.forEach { Turn(it) }
                    }
                    if (!s.busy && !typing) {
                        val asked = s.turns.map { it.question }.toSet()
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                        ) {
                            for (q in s.subject.suggestions.filter { it !in asked }) {
                                ActionPill(Icons.Filled.AutoAwesome, q) { controller.ask(q) }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 2.dp)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            if (draft.isEmpty()) Text("Ask a question", color = Hud.TextDim, fontSize = 15.sp)
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it.take(300) },
                                maxLines = 3,
                                textStyle = TextStyle(color = Hud.Text, fontSize = 15.sp),
                                cursorBrush = SolidColor(Hud.Gold),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send,
                                ),
                                keyboardActions = KeyboardActions(onSend = { send() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        val canSend = draft.isNotBlank() && !s.busy
                        IconButton(onClick = send, enabled = canSend) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send, contentDescription = "Send",
                                tint = if (canSend) Hud.Gold else Hud.TextDim,
                            )
                        }
                    }
                }
            }
            if (typing) Spacer(Modifier.height(12.dp)) else Text(
                ASK_NOTICE + if (s.usedBackground) " Uses text from Wikipedia (CC BY-SA)." else "",
                color = Hud.TextDim, fontSize = 11.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(top = 12.dp, bottom = 14.dp),
            )
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(text, color = Hud.Text, fontSize = 14.5.sp, lineHeight = 21.sp)
}

@Composable
private fun Turn(turn: AskTurn) {
    Text(
        turn.question, color = Hud.Gold, fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.background(Hud.Gold.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
    Spacer(Modifier.height(8.dp))
    if (turn.answer.isEmpty() && !turn.done) {
        Shimmer(Modifier.fillMaxWidth().height(12.dp), RoundedCornerShape(4.dp))
        Spacer(Modifier.height(8.dp))
        Shimmer(Modifier.fillMaxWidth(0.6f).height(12.dp), RoundedCornerShape(4.dp))
    } else {
        // Read out once it is finished, not on every new word.
        Box(if (turn.done) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier) { Body(turn.answer) }
    }
    turn.error?.let { Text(it, color = Color(0xFFFFB4A8), fontSize = 13.5.sp, lineHeight = 19.sp) }
    Spacer(Modifier.height(14.dp))
}
